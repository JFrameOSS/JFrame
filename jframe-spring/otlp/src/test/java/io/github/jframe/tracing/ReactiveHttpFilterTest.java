package io.github.jframe.tracing;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.autoconfigure.CoreAutoConfiguration;
import io.github.jframe.autoconfigure.OpenTelemetryAutoConfiguration;
import io.github.jframe.logging.HttpLogger;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_EXT_REQUEST_QUERY;
import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_EXT_RESPONSE_STATUS_CODE;
import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_PEER_SERVICE;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.USER_NAME;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.REQUEST_PREFIX;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.RESPONSE_PREFIX;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests {@link ReactiveHttpFilter}, as auto-configured with WebFlux present, against a local server. */
@DisplayName("Tracing - ReactiveHttpFilter")
class ReactiveHttpFilterTest extends UnitTest {

    private static final String HOST = "127.0.0.1";
    private static final String BODY = "{\"password\":\"secret123\",\"filler\":\"0123456789\"}";
    private static final int LOGGED_LENGTH = 35;
    private static final int LARGE_BODY_SIZE = 300 * 1024;

    private final List<Headers> receivedHeaders = new CopyOnWriteArrayList<>();
    private final Logger httpLogger = (Logger) LoggerFactory.getLogger(HttpLogger.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @Mock
    private SpanManager spanManager;
    @Mock
    private PasswordMasker passwordMasker;
    @Mock
    private SpanExporter spanExporter;
    @Captor
    private ArgumentCaptor<Collection<SpanData>> exportedSpans;

    private Level previousLevel;
    private HttpServer server;

    @Override
    @BeforeEach
    public void setUp() {
        try {
            server = HttpServer.create(new InetSocketAddress(HOST, 0), 0);
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
        server.createContext("/", this::respond);
        server.start();

        previousLevel = httpLogger.getLevel();
        httpLogger.setLevel(Level.DEBUG);
        appender.start();
        httpLogger.addAppender(appender);

        when(spanExporter.export(anyCollection())).thenReturn(CompletableResultCode.ofSuccess());
        when(spanExporter.shutdown()).thenReturn(CompletableResultCode.ofSuccess());
        setupEcsFields();
    }

    @Override
    @AfterEach
    public void tearDown() {
        httpLogger.detachAppender(appender);
        httpLogger.setLevel(previousLevel);
        server.stop(0);
        super.tearDown();
    }

    @Test
    @DisplayName("Should create exchange filter for reactive requests")
    void shouldReturnExchangeFilterWhenCreatingReactiveFilter() {
        // Given: A reactive filter
        final ReactiveHttpFilter httpFilter = new ReactiveHttpFilter(Optional.of(spanManager), passwordMasker);

        // When: Creating exchange filter for reactive web client
        final ExchangeFilterFunction exchangeFilter = httpFilter.getExchangeFilter(SERVICE_NAME_VALUE);

        // Then: Exchange filter is created
        assertThat(exchangeFilter, is(notNullValue()));
    }

    @Test
    @DisplayName("Should trace and log a WebClient call")
    void shouldTraceAndLogWebClientCall() {
        withFilter(false, filter -> {
            // Given: A WebClient using the filter, called within an active trace
            final WebClient client = aWebClient(filter);

            // When: Calling the server
            final String body = Context.current().with(anActiveSpan()).wrapSupplier(() -> get(client)).get();

            // Then: The caller receives the full body
            assertThat(body, is(equalTo(BODY)));

            // And: The call carries the trace context and correlation headers
            final Headers headers = receivedHeaders.getFirst();
            assertThat(headers.getFirst("traceparent"), containsString(TEST_TRACE_ID));
            assertThat(headers.getFirst(TX_ID_HEADER), is(equalTo(TEST_TX_ID)));
            assertThat(headers.getFirst(REQ_ID_HEADER), is(equalTo(TEST_REQUEST_ID)));

            // And: One finished span describes the call
            verify(spanExporter).export(exportedSpans.capture());
            final SpanData span = exportedSpans.getValue().iterator().next();
            assertThat(span.getTraceId(), is(equalTo(TEST_TRACE_ID)));
            assertThat(span.getAttributes().get(AttributeKey.stringKey(SPAN_PEER_SERVICE.getKey())), is(equalTo(SERVICE_NAME_VALUE)));
            assertThat(span.getAttributes().get(AttributeKey.longKey(SPAN_EXT_RESPONSE_STATUS_CODE.getKey())), is(equalTo(200L)));

            // And: Request and response are logged, the latter correlated, masked and truncated as configured
            assertThat(appender.list, hasSize(2));
            assertThat(appender.list.get(0).getFormattedMessage(), startsWith(REQUEST_PREFIX));
            assertThat(
                appender.list.get(1).getFormattedMessage(),
                allOf(
                    startsWith(RESPONSE_PREFIX),
                    containsString(TX_ID_HEADER + ": " + TEST_TX_ID),
                    containsString(BODY.substring(24, LOGGED_LENGTH) + "... [TRUNCATED"),
                    not(containsString("secret123"))
                )
            );
        });
    }

    @Test
    @DisplayName("Should log a WebClient call without exporting spans when tracing is disabled")
    void shouldLogWithoutSpansWhenTracingIsDisabled() {
        withFilter(true, filter -> {
            // Given: A WebClient created while tracing is disabled
            final WebClient client = aWebClient(filter);

            // When: Calling the server
            final String body = get(client);

            // Then: The call succeeds and is logged, without spans
            assertThat(body, is(equalTo(BODY)));
            assertThat(appender.list, hasSize(2));
            verify(spanExporter, never()).export(anyCollection());
        });
    }

    @Test
    @DisplayName("Should send the client span as parent of a WebClient call")
    void shouldSendClientSpanAsParentOfWebClientCall() {
        // Given: A request that already carries the caller's trace context
        final WebClient client = aWebClient(aFilterWith(aSpanManager()));
        final String callerTraceparent = "00-" + TEST_TRACE_ID + "-" + TEST_SPAN_ID + "-01";

        // When: Calling the server within an active trace
        Context.current()
            .with(anActiveSpan())
            .wrapSupplier(() -> client.get().header("traceparent", callerTraceparent).retrieve().bodyToMono(String.class).block())
            .get();

        // Then: The only traceparent sent identifies the client span, in the caller's trace
        final SpanData span = theExportedSpan();
        assertThat(span.getParentSpanId(), is(equalTo(TEST_SPAN_ID)));
        assertThat(
            receivedHeaders.getFirst().get("traceparent"),
            contains("00-" + TEST_TRACE_ID + "-" + span.getSpanId() + "-01")
        );
    }

    @Test
    @DisplayName("Should restore the MDC of the response thread")
    void shouldRestoreMdcOfResponseThread() {
        // Given: A response thread with its own transaction id and user, but no request id
        final WebClient client = aWebClient(aFilterWith(aSpanManager())).mutate()
            .filter((request, next) -> next.exchange(request).doOnNext(response -> {
                EcsFields.tag(TX_ID, "thread-tx-id");
                EcsFields.tag(USER_NAME, "thread-user");
            }))
            .build();

        // When: Reading the MDC on that thread after the call
        final List<Optional<String>> mdc = client.get().retrieve().bodyToMono(String.class).map(body -> {
            final List<Optional<String>> values = Stream.of(TX_ID, REQUEST_ID, USER_NAME)
                .map(field -> Optional.ofNullable(EcsFields.get(field)))
                .toList();
            EcsFields.clear(TX_ID, REQUEST_ID, USER_NAME);
            return values;
        }).block();

        // Then: The thread has its own values back
        assertThat(mdc, contains(Optional.of("thread-tx-id"), Optional.empty(), Optional.of("thread-user")));

        // And: The response was logged with the ids of the call
        assertThat(
            appender.list.getLast().getFormattedMessage(),
            allOf(containsString(TX_ID_HEADER + ": " + TEST_TX_ID), containsString(REQ_ID_HEADER + ": " + TEST_REQUEST_ID))
        );
    }

    @Test
    @DisplayName("Should not log ids of the response thread for a call without ids")
    void shouldNotLogIdsOfResponseThreadForCallWithoutIds() {
        // Given: A call without ids, answered on a thread that has one
        EcsFields.clear();
        final WebClient client = aWebClient(aFilterWith(aSpanManager())).mutate()
            .filter((request, next) -> next.exchange(request).doOnNext(response -> EcsFields.tag(TX_ID, "thread-tx-id")))
            .build();

        // When: Calling the server
        client.get().retrieve().bodyToMono(String.class).doOnTerminate(() -> EcsFields.clear(TX_ID)).block();

        // Then: The response log does not carry the id of the thread
        assertThat(appender.list.getLast().getFormattedMessage(), not(containsString("thread-tx-id")));
    }

    @Test
    @DisplayName("Should end the span once with an error when the connection is refused")
    void shouldEndSpanWithErrorWhenConnectionIsRefused() throws IOException {
        // Given: A port nobody listens on
        final SpanManager realSpanManager = aSpanManager();
        final int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        final WebClient client = aWebClient(aFilterWith(realSpanManager)).mutate().baseUrl("http://" + HOST + ":" + closedPort).build();

        // When: Calling it
        assertThrows(WebClientRequestException.class, () -> get(client));

        // Then: The span ended once, as an error with the exception recorded
        verify(realSpanManager).finishSpan(any());
        final SpanData span = theExportedSpan();
        assertThat(span.getStatus().getStatusCode(), is(StatusCode.ERROR));
        assertThat(span.getEvents(), hasSize(1));
        assertThat(span.getEvents().getFirst().getName(), is(equalTo("exception")));
    }

    @Test
    @DisplayName("Should keep URL secrets in the exception off the span")
    void shouldMaskUrlSecretsInRecordedException() {
        // Given: An exchange that fails with a secret in the message
        final IllegalStateException failure = new IllegalStateException("GET http://h?token=abc123 failed");
        final WebClient client = WebClient.builder()
            .filter(aFilterWith(aSpanManager()).getExchangeFilter(SERVICE_NAME_VALUE))
            .exchangeFunction(request -> Mono.error(failure))
            .baseUrl("http://" + HOST)
            .build();

        // When: Calling it
        final Throwable thrown = assertThrows(IllegalStateException.class, () -> get(client));

        // Then: The caller gets the original message and the span a masked one
        assertThat(thrown.getMessage(), containsString("abc123"));
        final String event = theExportedSpan().getEvents().getFirst().getAttributes().toString();
        assertThat(event, containsString("GET http://h?token=*** failed"));
        assertThat(event, not(containsString("abc123")));
    }

    @Test
    @DisplayName("Should end the span once when the call is cancelled before a response")
    void shouldEndSpanWhenCancelledBeforeResponse() throws InterruptedException {
        // Given: A call the server has received but not answered
        final SpanManager realSpanManager = aSpanManager();
        final CountDownLatch received = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        server.createContext("/slow", exchange -> {
            received.countDown();
            await(release);
            exchange.close();
        });
        final Disposable call = aWebClient(aFilterWith(realSpanManager)).get().uri("/slow").retrieve().bodyToMono(String.class).subscribe();

        try {
            assertThat(received.await(5, TimeUnit.SECONDS), is(true));

            // When: Cancelling the call
            call.dispose();

            // Then: The span ended once
            verify(realSpanManager).finishSpan(any());
            assertThat(theExportedSpan().getTraceId(), is(notNullValue()));
        } finally {
            release.countDown();
        }
    }

    @Test
    @DisplayName("Should not end the span again when the call is cancelled while reading the body")
    void shouldNotEndSpanAgainWhenCancelledWhileReadingBody() {
        // Given: A call that has its response headers but waits for the body
        final SpanManager realSpanManager = aSpanManager();
        final CountDownLatch release = new CountDownLatch(1);
        server.createContext("/slow-body", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().flush();
            await(release);
            exchange.close();
        });
        final Disposable call = aWebClient(aFilterWith(realSpanManager)).get()
            .uri("/slow-body")
            .retrieve()
            .bodyToMono(String.class)
            .subscribe();

        try {
            verify(realSpanManager, timeout(5000)).finishSpan(any());

            // When: Cancelling the call
            call.dispose();

            // Then: The span is not ended again
            verify(realSpanManager).finishSpan(any());
        } finally {
            release.countDown();
        }
    }

    private SpanManager aSpanManager() {
        final OpenTelemetry openTelemetry = aRecordingOpenTelemetry();
        return spy(new SpanManager(openTelemetry.getTracer("test"), openTelemetry, passwordMasker));
    }

    private ReactiveHttpFilter aFilterWith(final SpanManager manager) {
        final ReactiveHttpFilter filter = new ReactiveHttpFilter(Optional.of(manager), passwordMasker);
        setFieldValue(filter, "responseLength", RESPONSE_LENGTH);
        return filter;
    }

    private SpanData theExportedSpan() {
        verify(spanExporter).export(exportedSpans.capture());
        return exportedSpans.getValue().iterator().next();
    }

    private static void await(final CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void withFilter(final boolean tracingDisabled, final Consumer<ReactiveHttpFilter> test) {
        new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class, OpenTelemetryAutoConfiguration.class))
            .withPropertyValues(
                "jframe.application.name=test-service",
                "jframe.application.group=io.github.jframe",
                "jframe.application.version=0.0.1",
                "jframe.logging.response-length=" + LOGGED_LENGTH,
                "jframe.otlp.disabled=" + tracingDisabled
            )
            .withBean(OpenTelemetry.class, this::aRecordingOpenTelemetry)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .run(context -> test.accept(context.getBean(ReactiveHttpFilter.class)));
    }

    private OpenTelemetry aRecordingOpenTelemetry() {
        return OpenTelemetrySdk.builder()
            .setTracerProvider(SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(spanExporter)).build())
            .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
            .build();
    }

    private static Span anActiveSpan() {
        return Span.wrap(SpanContext.create(TEST_TRACE_ID, TEST_SPAN_ID, TraceFlags.getSampled(), TraceState.getDefault()));
    }

    private WebClient aWebClient(final ReactiveHttpFilter filter) {
        return WebClient.builder()
            .baseUrl("http://" + HOST + ":" + server.getAddress().getPort())
            .filter(filter.getExchangeFilter(SERVICE_NAME_VALUE))
            .build();
    }

    private static String get(final WebClient client) {
        return client.get().retrieve().bodyToMono(String.class).block();
    }

    private void respond(final HttpExchange exchange) throws IOException {
        try (exchange) {
            receivedHeaders.add(exchange.getRequestHeaders());
            exchange.sendResponseHeaders(200, BODY.length());
            exchange.getResponseBody().write(BODY.getBytes());
        }
    }

    @ParameterizedTest(name = "chunks={0}")
    @ValueSource(
        ints = {
            1,
            30
        }
    )
    @DisplayName("Should stream a body over the codec limit to the caller")
    void shouldStreamBodyOverCodecLimit(final int chunks) {
        withFilter(true, filter -> {
            // Given: A server that sends 300 KB
            serveLargeBody(chunks);

            // When: Reading the body as a stream
            final Long received = aWebClient(filter).get()
                .uri("/large")
                .retrieve()
                .bodyToFlux(DataBuffer.class)
                .map(ReactiveHttpFilterTest::releasedSize)
                .reduce(0L, Long::sum)
                .block();

            // Then: The caller receives it completely and only the start is logged
            assertThat(received, is(equalTo((long) LARGE_BODY_SIZE)));
            assertLargeBodyLoggedOnce();
        });
    }

    @ParameterizedTest(name = "chunks={0}")
    @ValueSource(
        ints = {
            1,
            30
        }
    )
    @DisplayName("Should complete a call that discards a body over the codec limit")
    void shouldCompleteCallThatDiscardsBodyOverCodecLimit(final int chunks) {
        withFilter(true, filter -> {
            // Given: A server that sends 300 KB
            serveLargeBody(chunks);
            final WebClient client = aWebClient(filter);

            // When: Calling it without reading the body
            final ResponseEntity<Void> entity = client.get().uri("/large").retrieve().toBodilessEntity().block();

            // Then: The call succeeds and only the start of the body is logged
            assertThat(entity.getStatusCode(), is(HttpStatus.OK));
            assertLargeBodyLoggedOnce();

            // And: Releasing the body explicitly behaves the same
            appender.list.clear();
            client.get().uri("/large").exchangeToMono(ClientResponse::releaseBody).block();
            assertLargeBodyLoggedOnce();
        });
    }

    @Test
    @DisplayName("Should keep secrets in the URL out of spans and logs")
    void shouldKeepUrlSecretsOutOfSpansAndLogs() {
        withFilter(false, filter -> {
            // Given: A URL with user info, a token and a harmless parameter
            final URI uri = URI.create(
                "http://jane:hunter2@" + HOST + ":" + server.getAddress().getPort() + "/?access_token=abc%26def&page=2"
            );

            // When: Calling it
            aWebClient(filter).get().uri(uri).retrieve().bodyToMono(String.class).block();

            // Then: Only the harmless parameter is traced and logged
            assertThat(
                theExportedSpan().getAttributes().get(AttributeKey.stringKey(SPAN_EXT_REQUEST_QUERY.getKey())),
                is(equalTo("access_token=***&page=2"))
            );
            assertThat(theExportedSpan().toString(), allOf(not(containsString("abc")), not(containsString("hunter2"))));
            assertThat(
                appender.list.getFirst().getFormattedMessage(),
                allOf(containsString("access_token=***&page=2"), not(containsString("abc")), not(containsString("hunter2")))
            );
        });
    }

    @Test
    @DisplayName("Should have the client span current when the exchange is called and subscribed")
    void shouldHaveClientSpanCurrentDuringExchange() {
        // Given: An exchange that records the current span
        final ExchangeFilterFunction filter = aFilterWith(aSpanManager()).getExchangeFilter(SERVICE_NAME_VALUE);
        final List<String> current = new CopyOnWriteArrayList<>();
        final ExchangeFunction exchange = request -> {
            current.add(Span.current().getSpanContext().getSpanId());
            return Mono.defer(() -> {
                current.add(Span.current().getSpanContext().getSpanId());
                return Mono.just(ClientResponse.create(HttpStatus.OK).build());
            });
        };

        // When: Calling it within an active trace
        final String afterwards = callWithin(anActiveSpan(), filter, exchange);

        // Then: The client span was current both times, and the caller's span is current again
        final String clientSpanId = theExportedSpan().getSpanId();
        assertThat(current, contains(clientSpanId, clientSpanId));
        assertThat(afterwards, is(equalTo(TEST_SPAN_ID)));
    }

    @Test
    @DisplayName("Should restore the caller's context when the exchange fails")
    void shouldRestoreCallerContextWhenExchangeFails() {
        // Given: Exchanges that throw or signal an error
        final ExchangeFilterFunction filter = aFilterWith(aSpanManager()).getExchangeFilter(SERVICE_NAME_VALUE);

        // When: Calling them within an active trace
        final String afterThrow = callWithin(anActiveSpan(), filter, request -> {
            throw new IllegalStateException("boom");
        });
        final String afterError = callWithin(anActiveSpan(), filter, request -> Mono.error(new IOException("boom")));

        // Then: The caller's span is current again
        assertThat(List.of(afterThrow, afterError), contains(TEST_SPAN_ID, TEST_SPAN_ID));
    }

    @Test
    @DisplayName("Should not leave the client span current on the response thread")
    void shouldNotLeaveClientSpanCurrentOnResponseThread() {
        // Given: A client called within an active trace
        final WebClient client = aWebClient(aFilterWith(aSpanManager()));

        // When: Reading the current span on the thread that delivers the body
        final Boolean valid = Context.current()
            .with(anActiveSpan())
            .wrapSupplier(
                () -> client.get()
                    .retrieve()
                    .bodyToMono(String.class)
                    .map(body -> Span.current().getSpanContext().isValid())
                    .block()
            )
            .get();

        // Then: No span is current there
        assertThat(valid, is(false));
    }

    @SuppressWarnings("try")
    private static String callWithin(final Span caller, final ExchangeFilterFunction filter, final ExchangeFunction exchange) {
        try (Scope scope = caller.makeCurrent()) {
            filter.filter(ClientRequest.create(HttpMethod.GET, URI.create("http://" + HOST)).build(), exchange).onErrorComplete().block();
            return Span.current().getSpanContext().getSpanId();
        }
    }

    private void serveLargeBody(final int chunks) {
        final byte[] chunk = "x".repeat(LARGE_BODY_SIZE / chunks).getBytes();
        server.createContext("/large", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                for (int index = 0; index < chunks; index++) {
                    exchange.getResponseBody().write(chunk);
                    exchange.getResponseBody().flush();
                }
            }
        });
    }

    private void assertLargeBodyLoggedOnce() {
        assertThat(appender.list, hasSize(2));
        assertThat(
            appender.list.getLast().getFormattedMessage(),
            endsWith("\t" + "x".repeat(LOGGED_LENGTH) + "... [TRUNCATED: " + LARGE_BODY_SIZE + " bytes]")
        );
    }

    private static long releasedSize(final DataBuffer buffer) {
        final int size = buffer.readableByteCount();
        DataBufferUtils.release(buffer);
        return size;
    }
}
