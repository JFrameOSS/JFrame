package io.github.jframe.factory;

import io.github.jframe.autoconfigure.properties.ApplicationProperties;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.security.OutboundAddressGuard;
import io.github.jframe.security.OutboundAddressRefusedException;
import io.github.jframe.tracing.HttpFilter;
import io.github.support.StubAddressResolverProvider;
import io.github.support.UnitTest;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Tests clients created with an {@link OutboundAddressGuard}, against local servers and stubbed host names. */
@DisplayName("Factory - Guarded RestClient")
class GuardedRestClientTest extends UnitTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String LOOPBACK = "127.0.0.1";
    private static final String LOOPBACK_RANGE = "127.0.0.1/32";
    private static final String STUBBED_HOST = "partner.test";
    private static final String BODY = "ok";

    private final HttpClientSSLFactory sslFactory = new HttpClientSSLFactory();
    private final TracedRestClientFactory factory = aRestClientFactory();
    private final List<String> requestedPaths = new CopyOnWriteArrayList<>();

    private HttpServer server;

    @Override
    @BeforeEach
    public void setUp() {
        try {
            server = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
        server.createContext("/", this::respond);
        server.start();
    }

    @Override
    @AfterEach
    public void tearDown() {
        server.stop(0);
        StubAddressResolverProvider.reset();
        super.tearDown();
    }

    @ParameterizedTest(name = "host={0}")
    @ValueSource(
        strings = {
            "localhost",
            LOOPBACK
        }
    )
    @DisplayName("Should refuse an internal host name or IP literal without opening a connection")
    void shouldRefuseInternalHostWithoutOpeningConnection(final String host) throws IOException {
        // Given: A listening internal server, and a client that allows no internal addresses
        try (ServerSocket listener = new ServerSocket(0, 5, InetAddress.getByName(LOOPBACK))) {
            final RestClient client = aGuardedClient();

            // When: Calling that server
            final ResourceAccessException exception = assertThrows(
                ResourceAccessException.class,
                () -> get(client, "http://" + host + ":" + listener.getLocalPort())
            );

            // Then: The call is refused by the guard
            assertThat(exception.getCause(), is(instanceOf(OutboundAddressRefusedException.class)));

            // And: The first connection the listener sees is the test's own
            try (Socket ownConnection = new Socket(LOOPBACK, listener.getLocalPort()); Socket firstAccepted = listener.accept()) {
                assertThat(firstAccepted.getPort(), is(equalTo(ownConnection.getLocalPort())));
            }
        }
    }

    @Test
    @DisplayName("Should refuse a host when only one of its addresses is allowed")
    void shouldRefuseHostWhenOnlyOneOfItsAddressesIsAllowed() throws IOException {
        // Given: A host resolving to an allowed address first, then a refused one
        StubAddressResolverProvider.stub(STUBBED_HOST, InetAddress.getByName(LOOPBACK), InetAddress.getByName("::1"));
        final RestClient client = aGuardedClient(LOOPBACK_RANGE);

        // When: Calling that host
        final ResourceAccessException exception =
            assertThrows(ResourceAccessException.class, () -> get(client, urlOf(STUBBED_HOST)));

        // Then: The call is refused by the guard
        assertThat(exception.getCause(), is(instanceOf(OutboundAddressRefusedException.class)));
    }

    @Test
    @DisplayName("Should refuse a redirect from an allowed address to a refused one")
    void shouldRefuseRedirectToRefusedAddress() {
        // Given: A client that may call the redirecting server, but not its target [::1]
        final RestClient client = aGuardedClient(LOOPBACK_RANGE);

        // When: Following the redirect
        final ResourceAccessException exception =
            assertThrows(ResourceAccessException.class, () -> get(client, urlOf(LOOPBACK) + "/redirect"));

        // Then: The first call went through and the redirected one is refused by the guard
        assertThat(requestedPaths, contains("/redirect"));
        assertThat(exception.getCause(), is(instanceOf(OutboundAddressRefusedException.class)));
    }

    @Test
    @DisplayName("Should reach an allowed address with a single lookup")
    void shouldReachAllowedAddressWithSingleLookup() throws IOException {
        // Given: A host resolving to an explicitly allowed internal address
        StubAddressResolverProvider.stub(STUBBED_HOST, InetAddress.getByName(LOOPBACK));
        final RestClient client = aGuardedClient(LOOPBACK_RANGE);

        // When: Calling that host
        final String body = get(client, urlOf(STUBBED_HOST));

        // Then: The call goes through after one lookup
        assertThat(body, is(equalTo(BODY)));
        assertThat(StubAddressResolverProvider.lookups(), contains(STUBBED_HOST));

        // And: A second lookup would have been recorded, not hidden by the JDK cache
        InetAddress.getByName(STUBBED_HOST);
        assertThat(StubAddressResolverProvider.lookups(), contains(STUBBED_HOST, STUBBED_HOST));
    }

    @Test
    @DisplayName("Should connect to the verified address when DNS answers change between lookups")
    void shouldConnectToVerifiedAddressWhenDnsAnswersChange() throws IOException {
        // Given: A host resolving to the allowed server first, and to a refused address afterwards
        StubAddressResolverProvider.stubChanging(STUBBED_HOST, InetAddress.getByName(LOOPBACK), InetAddress.getByName("::1"));
        final RestClient client = aGuardedClient(LOOPBACK_RANGE);

        // When: Calling that host
        final String body = get(client, urlOf(STUBBED_HOST) + "/verified");

        // Then: The server at the verified address answers
        assertThat(body, is(equalTo(BODY)));
        assertThat(requestedPaths, contains("/verified"));

        // And: The next lookup returns the refused address
        assertThat(InetAddress.getByName(STUBBED_HOST), is(equalTo(InetAddress.getByName("::1"))));
    }

    @Test
    @DisplayName("Should name the guard when it is null at creation")
    void shouldRejectNullGuardAtCreation() {
        // When: Creating a client and a request factory with a null guard
        final NullPointerException builderException = assertThrows(
            NullPointerException.class,
            () -> factory.builder("partner", TIMEOUT, TIMEOUT, TlsOptions.defaultTrustStore(), null)
        );
        final NullPointerException requestFactoryException = assertThrows(
            NullPointerException.class,
            () -> sslFactory.createRequestFactory(TlsOptions.defaultTrustStore(), TIMEOUT, TIMEOUT, null)
        );

        // Then: Both messages name the guard
        assertThat(builderException.getMessage(), containsStringIgnoringCase("guard must not be null"));
        assertThat(requestFactoryException.getMessage(), containsStringIgnoringCase("guard must not be null"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("routesToRequestFactory")
    @DisplayName("Should refuse to replace the request factory and keep the guard")
    void shouldRefuseToReplaceRequestFactoryAndKeepGuard(final String route, final UnaryOperator<RestClient.Builder> derivation) {
        // Given: A builder derived from a guarded one, for a client that allows no internal addresses
        final RestClient.Builder builder = derivation.apply(aGuardedBuilder());

        // When: Replacing its request factory
        final IllegalStateException exception = assertThrows(
            IllegalStateException.class,
            () -> builder.requestFactory(new SimpleClientHttpRequestFactory())
        );

        // Then: The message names the guard and the alternative
        assertThat(exception.getMessage(), containsString("address guard"));
        assertThat(exception.getMessage(), containsString("builder(...)"));

        // And: The builder still creates guarded clients
        final ResourceAccessException refusal =
            assertThrows(ResourceAccessException.class, () -> get(builder.build(), urlOf(LOOPBACK)));
        assertThat(refusal.getCause(), is(instanceOf(OutboundAddressRefusedException.class)));
        assertThat(requestedPaths, is(empty()));
    }

    @Test
    @DisplayName("Should refuse to bind a mock server to a guarded builder")
    void shouldRefuseToBindMockServer() {
        // Given: A guarded builder
        final RestClient.Builder builder = aGuardedBuilder();

        // When & Then: Binding fails, because it replaces the request factory
        assertThrows(IllegalStateException.class, () -> MockRestServiceServer.bindTo(builder).build());
    }

    @Test
    @DisplayName("Should allow replacing the request factory of an unguarded builder")
    void shouldAllowReplacingRequestFactoryOfUnguardedBuilder() {
        // Given: An unguarded builder bound to a mock server, which replaces its request factory
        final RestClient.Builder builder = factory.builder("partner", TIMEOUT, TIMEOUT);
        MockRestServiceServer.bindTo(builder).build().expect(requestTo("/mocked")).andRespond(withSuccess("mocked", MediaType.TEXT_PLAIN));

        // When: Calling through the built client
        final String body = get(builder.build(), "/mocked");

        // Then: The mock server answers
        assertThat(body, is(equalTo("mocked")));
    }

    @Test
    @DisplayName("Should keep customisations and independent clones on a guarded builder")
    void shouldKeepCustomisationsAndIndependentClones() {
        // Given: A guarded builder, and a clone and a mutated client with their own base URL
        final RestClient.Builder original = aGuardedBuilder(LOOPBACK_RANGE).baseUrl(urlOf(LOOPBACK) + "/original");
        final RestClient cloned = original.clone().baseUrl(urlOf(LOOPBACK) + "/cloned").build();
        final RestClient mutated = original.build().mutate().apply(builder -> builder.baseUrl(urlOf(LOOPBACK) + "/mutated")).build();

        // When: Calling through each
        get(original.build(), "/1");
        get(cloned, "/2");
        get(mutated, "/3");

        // Then: Each uses its own base URL
        assertThat(requestedPaths, contains("/original/1", "/cloned/2", "/mutated/3"));
    }

    @Test
    @DisplayName("Should surface builder exceptions unwrapped and stay equal to itself")
    void shouldSurfaceBuilderExceptionsUnwrapped() {
        // Given: A guarded builder and a failing customiser
        final RestClient.Builder builder = aGuardedBuilder();
        final UnsupportedOperationException failure = new UnsupportedOperationException();

        // When & Then: Spring's and the caller's own exceptions arrive as thrown
        assertThrows(IllegalArgumentException.class, () -> builder.requestInterceptor(null));
        assertThat(
            assertThrows(UnsupportedOperationException.class, () -> builder.apply(ignored -> {
                throw failure;
            })),
            is(sameInstance(failure))
        );

        // And: The builder and its client can be used in collections
        final RestClient client = builder.build();
        assertThat(builder, is(equalTo(builder)));
        assertThat(client, is(equalTo(client)));
    }

    private static Stream<Arguments> routesToRequestFactory() {
        return Stream.of(
            aRoute("builder", builder -> builder),
            aRoute("chained call", builder -> builder.defaultHeader("X-Caller", "test")),
            aRoute("clone", RestClient.Builder::clone),
            aRoute("apply result", builder -> builder.apply(ignored -> {})),
            aRoute("apply consumer", GuardedRestClientTest::captureFromApply),
            aRoute("mutate", builder -> builder.build().mutate()),
            aRoute("mutate twice", builder -> builder.build().mutate().build().mutate())
        );
    }

    private static Arguments aRoute(final String name, final UnaryOperator<RestClient.Builder> derivation) {
        return Arguments.of(name, derivation);
    }

    private static RestClient.Builder captureFromApply(final RestClient.Builder builder) {
        final AtomicReference<RestClient.Builder> captured = new AtomicReference<>();
        builder.apply(captured::set);
        return captured.get();
    }

    private RestClient aGuardedClient(final String... allowedRanges) {
        return aGuardedBuilder(allowedRanges).build();
    }

    private RestClient.Builder aGuardedBuilder(final String... allowedRanges) {
        return factory
            .builder("partner", TIMEOUT, TIMEOUT, TlsOptions.defaultTrustStore(), OutboundAddressGuard.create(allowedRanges));
    }

    private TracedRestClientFactory aRestClientFactory() {
        final ApplicationProperties properties = new ApplicationProperties();
        properties.setName("test-service");
        properties.setVersion("0.0.1");
        return new TracedRestClientFactory(
            new StaticListableBeanFactory().getBeanProvider(RestClient.Builder.class),
            new HttpFilter(Optional.empty(), new PasswordMasker(List.of("password"))),
            sslFactory,
            properties
        );
    }

    private void respond(final HttpExchange exchange) throws IOException {
        try (exchange) {
            final String path = exchange.getRequestURI().getPath();
            requestedPaths.add(path);
            if ("/redirect".equals(path)) {
                exchange.getResponseHeaders().add("Location", urlOf("[::1]") + "/internal");
                exchange.sendResponseHeaders(302, -1);
                return;
            }
            exchange.sendResponseHeaders(200, BODY.length());
            exchange.getResponseBody().write(BODY.getBytes());
        }
    }

    private String urlOf(final String host) {
        return "http://" + host + ":" + server.getAddress().getPort();
    }

    private static String get(final RestClient client, final String url) {
        return client.get().uri(url).retrieve().body(String.class);
    }
}
