package io.github.jframe.factory;

import io.github.jframe.autoconfigure.CoreAutoConfiguration;
import io.github.jframe.autoconfigure.OpenTelemetryAutoConfiguration;
import io.github.support.UnitTest;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_PEER_SERVICE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Tests {@link TracedRestClientFactory} as auto-configured, against local servers. */
@DisplayName("Factory - TracedRestClientFactory")
class TracedRestClientFactoryTest extends UnitTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final Duration LONG_TIMEOUT = Duration.ofSeconds(30);
    private static final String HOST = "127.0.0.1";
    private static final String PASSWORD = "changeit";
    private static final String BODY = "ok";
    private static final String APP_HEADER = "X-App";
    private static final String CALLER_HEADER = "X-Caller";

    private final List<Headers> receivedHeaders = new CopyOnWriteArrayList<>();
    private final List<SpanData> exportedSpans = new CopyOnWriteArrayList<>();
    private final CountDownLatch slowResponse = new CountDownLatch(1);

    private HttpServer server;

    @TempDir
    private Path tempDir;

    @Override
    @BeforeEach
    public void setUp() {
        try {
            server = HttpServer.create(aLoopbackAddress(), 0);
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
        start(server);
    }

    @Override
    @AfterEach
    public void tearDown() {
        slowResponse.countDown();
        server.stop(0);
        super.tearDown();
    }

    @Test
    @DisplayName("Should trace each client under its own service name")
    void shouldTraceEachClientUnderItsOwnServiceName() {
        withFactory(factory -> {
            // Given: Two clients for different services
            final RestClient orders = factory.builder("orders", TIMEOUT, TIMEOUT).build();
            final RestClient payments = factory.builder("payments", TIMEOUT, TIMEOUT).build();

            // When: Both are called
            get(orders, urlOf(server));
            get(payments, urlOf(server));

            // Then: Each call has exactly one span, naming its own service
            assertThat(tracedServices(), contains("orders", "payments"));
        });
    }

    @Test
    @DisplayName("Should send application headers without leaking caller headers into the next client")
    void shouldSendApplicationHeadersWithoutLeakingCallerHeaders() {
        withFactory(factory -> {
            // Given: A client customised by its caller, and a second client
            final RestClient first = factory.builder("orders", TIMEOUT, TIMEOUT).defaultHeader(CALLER_HEADER, "first").build();
            final RestClient second = factory.builder("orders", TIMEOUT, TIMEOUT).build();

            // When: Both are called
            get(first, urlOf(server));
            get(second, urlOf(server));

            // Then: Both identify the application and keep its customisation
            for (final Headers headers : receivedHeaders) {
                assertThat(headers.get("User-Agent"), contains("test-service/0.0.1"));
                assertThat(headers.get(APP_HEADER), contains("customised"));
            }

            // And: Only the first carries the caller's header
            assertThat(receivedHeaders.get(0).getFirst(CALLER_HEADER), is(equalTo("first")));
            assertThat(receivedHeaders.get(1).getFirst(CALLER_HEADER), is(nullValue()));
        });
    }

    @ParameterizedTest(name = "connect={0}, read={1}")
    @CsvSource(
        {
            "PT0S, PT5S, connect",
            "PT-1S, PT5S, connect",
            "PT5S, PT0S, read",
            "PT5S, PT-1S, read"
        }
    )
    @DisplayName("Should name the offending timeout when it is zero or less")
    void shouldRejectTimeoutWhenZeroOrLess(final Duration connectTimeout, final Duration readTimeout, final String timeoutName) {
        withFactory(factory -> {
            // When: Requesting a builder with an invalid timeout
            final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> factory.builder("orders", connectTimeout, readTimeout)
            );

            // Then: The message names that timeout
            assertThat(exception.getMessage(), containsStringIgnoringCase(timeoutName));
        });
    }

    @ParameterizedTest(name = "read={0}")
    @ValueSource(
        strings = {
            "PT0.2S",
            "PT0.000000001S"
        }
    )
    @DisplayName("Should fail when the server is slower than a sub-second read timeout")
    void shouldFailWhenServerIsSlowerThanReadTimeout(final Duration readTimeout) {
        withFactory(factory -> {
            // Given: A client with a sub-second read timeout
            final RestClient client = factory.builder("orders", TIMEOUT, readTimeout).build();

            // When & Then: The call fails before the slow server answers
            assertThrows(ResourceAccessException.class, () -> get(client, urlOf(server) + "/slow"));
        });
    }

    /** Uses a silent TLS peer: a stalled TCP connect cannot be reproduced portably on loopback. */
    @ParameterizedTest(name = "connect={0}")
    @ValueSource(
        strings = {
            "PT0.2S",
            "PT0.000000001S"
        }
    )
    @DisplayName("Should fail when the connection is not established within a sub-second connect timeout")
    void shouldFailWhenConnectionIsNotEstablishedWithinConnectTimeout(final Duration connectTimeout) {
        withFactory(factory -> {
            // Given: A peer that never answers the TLS handshake, and a read timeout too long to interfere
            try (ServerSocket silentPeer = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
                final RestClient client = factory.builder("orders", connectTimeout, LONG_TIMEOUT).build();
                final String url = "https://" + HOST + ":" + silentPeer.getLocalPort();

                // When & Then: The call fails well before the read timeout
                assertTimeoutPreemptively(
                    TIMEOUT,
                    () -> assertThrows(ResourceAccessException.class, () -> get(client, url))
                );
            } catch (final IOException exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    @Test
    @DisplayName("Should verify certificates unless the TLS choice says otherwise")
    void shouldVerifyCertificatesUnlessTlsChoiceSaysOtherwise() throws Exception {
        // Given: A server with a self-signed certificate
        final HttpServer httpsServer = aSelfSignedHttpsServer();
        try {
            withFactory(factory -> {
                final RestClient verifying = factory.builder("orders", TIMEOUT, TIMEOUT).build();
                final RestClient trusting = factory.builder("orders", TIMEOUT, TIMEOUT, TlsOptions.trustAll()).build();
                final String url = "https://" + HOST + ":" + httpsServer.getAddress().getPort();

                // When: Calling without a TLS choice
                final ResourceAccessException exception =
                    assertThrows(ResourceAccessException.class, () -> get(verifying, url));

                // Then: The certificate is rejected
                assertThat(exception.getCause(), is(instanceOf(SSLException.class)));

                // And: The explicit trust-all choice is honoured
                assertThat(get(trusting, url), is(equalTo(BODY)));
            });
        } finally {
            httpsServer.stop(0);
        }
    }

    @Test
    @DisplayName("Should leave a singleton application builder untouched when creating clients from it")
    void shouldLeaveApplicationBuilderUntouchedWhenItIsSingleton() {
        // Given: A singleton application builder that sets its own User-Agent
        final RestClient.Builder applicationBuilder = RestClient.builder().defaultHeader("User-Agent", "original/1.0");
        withFactory(false, BeanDefinition.SCOPE_SINGLETON, () -> applicationBuilder, factory -> {
            final RestClient orders = factory.builder("orders", TIMEOUT, TIMEOUT).build();
            final RestClient payments = factory.builder("payments", TIMEOUT, TIMEOUT).build();

            // When: Both clients are called, then one built from the application's own builder
            get(orders, urlOf(server));
            get(payments, urlOf(server));
            get(applicationBuilder.build(), urlOf(server));

            // Then: Each request carries exactly one User-Agent, and the application's own is unchanged
            final List<List<String>> userAgents = receivedHeaders.stream().map(headers -> headers.get("User-Agent")).toList();
            assertThat(
                userAgents,
                contains(List.of("test-service/0.0.1"), List.of("test-service/0.0.1"), List.of("original/1.0"))
            );

            // And: Only the factory's clients are traced, once each
            assertThat(tracedServices(), contains("orders", "payments"));
        });
    }

    @Test
    @DisplayName("Should identify the application without exporting spans when tracing is disabled")
    void shouldSendUserAgentWithoutSpansWhenTracingIsDisabled() {
        withFactory(true, BeanDefinition.SCOPE_PROTOTYPE, RestClient::builder, factory -> {
            // Given: A client created while tracing is disabled
            final RestClient client = factory.builder("orders", TIMEOUT, TIMEOUT).build();

            // When: It is called
            final String body = get(client, urlOf(server));

            // Then: The call succeeds and identifies the application, without spans
            assertThat(body, is(equalTo(BODY)));
            assertThat(receivedHeaders.get(0).get("User-Agent"), contains("test-service/0.0.1"));
            assertThat(exportedSpans, is(empty()));
        });
    }

    private List<String> tracedServices() {
        return exportedSpans.stream()
            .map(span -> span.getAttributes().get(AttributeKey.stringKey(SPAN_PEER_SERVICE.getKey())))
            .toList();
    }

    private void withFactory(final Consumer<TracedRestClientFactory> test) {
        withFactory(
            false,
            BeanDefinition.SCOPE_PROTOTYPE,
            () -> RestClient.builder().defaultHeader(APP_HEADER, "customised"),
            test
        );
    }

    private void withFactory(
        final boolean tracingDisabled,
        final String builderScope,
        final Supplier<RestClient.Builder> applicationBuilder,
        final Consumer<TracedRestClientFactory> test) {
        new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class, OpenTelemetryAutoConfiguration.class))
            .withPropertyValues(
                "jframe.application.name=test-service",
                "jframe.application.group=io.github.jframe",
                "jframe.application.version=0.0.1",
                "jframe.otlp.disabled=" + tracingDisabled
            )
            .withBean(OpenTelemetry.class, this::aRecordingOpenTelemetry)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(RestClient.Builder.class, applicationBuilder, definition -> definition.setScope(builderScope))
            .run(context -> test.accept(context.getBean(TracedRestClientFactory.class)));
    }

    private OpenTelemetry aRecordingOpenTelemetry() {
        final SpanExporter exporter = new SpanExporter() {

            @Override
            public CompletableResultCode export(final Collection<SpanData> spans) {
                exportedSpans.addAll(spans);
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public CompletableResultCode flush() {
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public CompletableResultCode shutdown() {
                return CompletableResultCode.ofSuccess();
            }
        };
        return OpenTelemetrySdk.builder()
            .setTracerProvider(SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build())
            .build();
    }

    private HttpServer aSelfSignedHttpsServer() throws Exception {
        final Path keyStorePath = tempDir.resolve("server.p12");
        final Process keytool = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
            "-genkeypair",
            "-alias",
            "server",
            "-keyalg",
            "RSA",
            "-dname",
            "CN=" + HOST,
            "-ext",
            "san=ip:" + HOST,
            "-storetype",
            "PKCS12",
            "-keystore",
            keyStorePath.toString(),
            "-storepass",
            PASSWORD
        ).inheritIO().start();
        assertThat("keytool exit code", keytool.waitFor(), is(0));

        final KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(keyStorePath)) {
            keyStore.load(input, PASSWORD.toCharArray());
        }
        final KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keyStore, PASSWORD.toCharArray());
        final SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagers.getKeyManagers(), null, null);

        final HttpsServer httpsServer = HttpsServer.create(aLoopbackAddress(), 0);
        httpsServer.setHttpsConfigurator(new HttpsConfigurator(sslContext));
        start(httpsServer);
        return httpsServer;
    }

    private void start(final HttpServer target) {
        target.createContext("/", this::respond);
        target.createContext("/slow", exchange -> {
            try {
                slowResponse.await(3, TimeUnit.SECONDS);
            } catch (final InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            respond(exchange);
        });
        target.start();
    }

    private void respond(final HttpExchange exchange) throws IOException {
        try (exchange) {
            receivedHeaders.add(exchange.getRequestHeaders());
            exchange.sendResponseHeaders(200, BODY.length());
            exchange.getResponseBody().write(BODY.getBytes());
        }
    }

    private static InetSocketAddress aLoopbackAddress() {
        return new InetSocketAddress(HOST, 0);
    }

    private static String urlOf(final HttpServer target) {
        return "http://" + HOST + ":" + target.getAddress().getPort();
    }

    private static String get(final RestClient client, final String url) {
        return client.get().uri(url).retrieve().body(String.class);
    }
}
