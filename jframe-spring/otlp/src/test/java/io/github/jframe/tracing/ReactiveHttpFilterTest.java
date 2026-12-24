package io.github.jframe.tracing;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.autoconfigure.CoreAutoConfiguration;
import io.github.jframe.autoconfigure.OpenTelemetryAutoConfiguration;
import io.github.jframe.logging.HttpLogger;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClient;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_EXT_RESPONSE_STATUS_CODE;
import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_PEER_SERVICE;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.REQUEST_PREFIX;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.RESPONSE_PREFIX;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests {@link ReactiveHttpFilter}, as auto-configured with WebFlux present, against a local server. */
@DisplayName("Tracing - ReactiveHttpFilter")
class ReactiveHttpFilterTest extends UnitTest {

    private static final String HOST = "127.0.0.1";
    private static final String BODY = "{\"password\":\"secret123\",\"filler\":\"0123456789\"}";
    private static final int LOGGED_LENGTH = 35;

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
}
