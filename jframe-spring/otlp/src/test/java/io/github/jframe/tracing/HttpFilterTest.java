package io.github.jframe.tracing;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.logging.HttpLogger;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link HttpFilter}.
 *
 * <p>Verifies the HttpFilter functionality including:
 * <ul>
 * <li>Request interceptor creation and header injection</li>
 * <li>Span creation and enrichment</li>
 * <li>Response logging and body masking</li>
 * <li>Span cleanup on completion</li>
 * </ul>
 */
@DisplayName("Tracing - HttpFilter")
class HttpFilterTest extends UnitTest {

    @Mock
    private SpanManager spanManager;
    @Mock
    private PasswordMasker passwordMasker;
    @Mock
    private ClientHttpRequestExecution execution;
    @Mock
    private ClientHttpResponse clientHttpResponse;
    @Mock
    private Span span;
    @Mock
    private SpanContext spanContext;
    @Mock
    private SpanExporter spanExporter;
    @Captor
    private ArgumentCaptor<Collection<SpanData>> exportedSpans;

    private HttpFilter httpFilter;

    private final List<Runnable> cleanups = new ArrayList<>();

    @Override
    @BeforeEach
    public void setUp() {
        httpFilter = new HttpFilter(Optional.of(spanManager), passwordMasker);
        setFieldValue(httpFilter, "responseLength", RESPONSE_LENGTH);

        setupEcsFields();
        setupSpanMocks();
        setupPasswordMasker();
    }

    @Test
    @DisplayName("Should create request interceptor and inject headers")
    void shouldInjectEcsHeadersWhenInterceptingRequest() throws IOException {
        // Given: A mock HTTP request with execution chain
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);

        // And: Span manager creates outbound span
        when(spanManager.createOutboundSpan(any(), any(), eq(SERVICE_NAME_VALUE))).thenReturn(span);
        setupSuccessfulResponse();

        // When: Using the request interceptor
        final ClientHttpRequestInterceptor interceptor = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE);
        final ClientHttpResponse response = interceptor.intercept(request, body, execution);

        // Then: Correlation headers (transaction-id and request-id) are injected
        verify(request.getHeaders()).add(REQ_ID_HEADER, TEST_REQUEST_ID);
        verify(request.getHeaders()).add(TX_ID_HEADER, TEST_TX_ID);

        // And: x-trace-id custom header is NOT added (removed; W3C traceparent replaces it)
        verify(request.getHeaders(), never()).add(eq("x-trace-id"), anyString());

        // And: W3C trace context is injected via OpenTelemetry propagator (traceparent header)
        verify(spanManager).injectTraceContext(request.getHeaders());
        verify(spanManager).createOutboundSpan(HttpMethod.GET, request.getURI(), SERVICE_NAME_VALUE);
        assertThat(response, is(notNullValue()));
    }

    @Test
    @DisplayName("Should enrich and finish span after successful response")
    void shouldEnrichAndFinishSpanWhenResponseIsSuccessful() throws IOException {
        // Given: A mock HTTP request with successful response
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        when(spanManager.createOutboundSpan(any(), any(), eq(SERVICE_NAME_VALUE))).thenReturn(span);
        setupSuccessfulResponse();

        // When: Using the request interceptor
        final ClientHttpRequestInterceptor interceptor = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE);
        interceptor.intercept(request, body, execution);

        // Then: Span is enriched with response details
        verify(spanManager).enrichOutboundSpan(eq(span), any(HttpStatusCode.class), any(HttpHeaders.class));

        // And: Span is properly finished
        verify(spanManager).finishSpan(span);
    }

    @Test
    @DisplayName("Should record exception and finish span when exception occurs")
    void shouldRecordExceptionAndFinishSpanWhenExceptionOccurs() throws IOException {
        // Given: A mock HTTP request that throws exception during execution
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();
        when(execution.execute(any(), any())).thenThrow(new IOException("Network error"));
        when(spanManager.createOutboundSpan(any(), any(), eq(SERVICE_NAME_VALUE))).thenReturn(span);

        // When: Using the request interceptor throws exception
        final ClientHttpRequestInterceptor interceptor = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE);
        try {
            interceptor.intercept(request, body, execution);
        } catch (final IOException exception) {
            // Expected exception
        }

        // Then: Exception is recorded on span via OTLP API
        verify(span).recordException(any(IOException.class), any(Attributes.class));
        verify(span).setStatus(StatusCode.ERROR);

        // And: Span is still finished despite exception
        verify(spanManager).finishSpan(span);

        // And: Span enrichment was never called
        verify(spanManager, never()).enrichOutboundSpan(any(), any(), any());
    }

    @Test
    @DisplayName("Should work without span manager")
    void shouldStillWorkWhenSpanManagerIsAbsent() throws IOException {
        // Given: HttpFilter without SpanManager
        final HttpFilter filterWithoutSpan = new HttpFilter(Optional.empty(), passwordMasker);
        setFieldValue(filterWithoutSpan, "responseLength", RESPONSE_LENGTH);

        // And: A mock HTTP request with successful response
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();

        // When: Using the request interceptor without span manager
        final ClientHttpRequestInterceptor interceptor = filterWithoutSpan.getRequestInterceptor(SERVICE_NAME_VALUE);
        final ClientHttpResponse response = interceptor.intercept(request, body, execution);

        // Then: Request still processes successfully
        assertThat(response, is(notNullValue()));

        // And: No span operations were attempted
        verify(spanManager, never()).createOutboundSpan(any(), any(), any());
    }

    @Test
    @DisplayName("Should handle response with various status codes")
    void shouldHandleAllStatusCodesWhenProcessingResponse() throws IOException {
        // Given: A mock HTTP request with 404 error response
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        when(spanManager.createOutboundSpan(any(), any(), eq(SERVICE_NAME_VALUE))).thenReturn(span);

        // And: Response has 404 status
        when(clientHttpResponse.getStatusCode()).thenReturn(HttpStatus.NOT_FOUND);
        when(clientHttpResponse.getHeaders()).thenReturn(new HttpHeaders());
        when(clientHttpResponse.getBody()).thenReturn(new ByteArrayInputStream("Not Found".getBytes()));

        // When: Using the request interceptor
        final ClientHttpRequestInterceptor interceptor = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE);
        final ClientHttpResponse response = interceptor.intercept(request, body, execution);

        // Then: Response is handled correctly
        assertThat(response, is(notNullValue()));
        assertThat(response.getStatusCode(), is(HttpStatus.NOT_FOUND));

        // And: Span is enriched with error status
        verify(spanManager).enrichOutboundSpan(eq(span), eq(HttpStatus.NOT_FOUND), any(HttpHeaders.class));
    }

    @Test
    @DisplayName("Should mask response body based on password masker")
    void shouldMaskResponseWhenSensitiveDataIsPresent() throws IOException {
        // Given: A mock HTTP request
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final byte[] body = aRequestBody();

        // And: Response contains sensitive data
        final String responseBody = "{\"password\":\"secret123\"}";
        final String maskedResponse = "{\"password\":\"***\"}";
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        when(spanManager.createOutboundSpan(any(), any(), eq(SERVICE_NAME_VALUE))).thenReturn(span);
        when(clientHttpResponse.getStatusCode()).thenReturn(HttpStatus.OK);
        when(clientHttpResponse.getHeaders()).thenReturn(new HttpHeaders());
        when(clientHttpResponse.getBody()).thenReturn(new ByteArrayInputStream(responseBody.getBytes()));
        when(passwordMasker.maskPasswordsIn(responseBody)).thenReturn(maskedResponse);
        captureHttpLogger(Level.DEBUG);

        // When: Using the request interceptor
        final ClientHttpRequestInterceptor interceptor = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE);
        interceptor.intercept(request, body, execution).getBody().readAllBytes();

        // Then: Password masker is called to mask sensitive data
        verify(passwordMasker).maskPasswordsIn(responseBody);
    }

    @Test
    @DisplayName("Should mask credential request headers in debug log")
    void shouldMaskCredentialHeadersWhenLoggingRequest() throws IOException {
        // Given: A request carrying credentials and DEBUG logging captured
        final ClientHttpRequest request = aMockedClientHttpRequest();
        request.getHeaders().add(HttpHeaders.AUTHORIZATION, "Bearer secret-token");
        request.getHeaders().add(HttpHeaders.COOKIE, "SESSION=secret-session");
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();
        final ListAppender<ILoggingEvent> appender = captureHttpLogger(Level.DEBUG);

        // When: Intercepting the request
        httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE).intercept(request, aRequestBody(), execution);

        // Then: Credentials never reach the log
        final String logged = appender.list.toString();
        assertThat(logged, containsString("Authorization: ***"));
        assertThat(logged, not(containsString("secret-token")));
        assertThat(logged, not(containsString("secret-session")));
    }

    @Test
    @DisplayName("Should return the response before its body is read when DEBUG is enabled")
    void shouldReturnResponseBeforeBodyIsRead() throws IOException {
        // Given: DEBUG logging and a response with a body
        final ClientHttpRequest request = aMockedClientHttpRequest();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();
        final ListAppender<ILoggingEvent> appender = captureHttpLogger(Level.DEBUG);

        // When: Intercepting the request
        final ClientHttpResponse response = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE)
            .intercept(request, aRequestBody(), execution);

        // Then: Only the request is logged and the body is unread
        verify(clientHttpResponse, never()).getBody();
        assertThat(appender.list, hasSize(1));

        // And: The response is logged once the caller has read it
        assertThat(new String(response.getBody().readAllBytes()), is("response"));
        assertThat(appender.list, hasSize(2));
        assertThat(appender.list.getLast().getFormattedMessage(), containsString("\tresponse"));
    }

    @Test
    @DisplayName("Should not buffer response body when DEBUG is disabled")
    void shouldNotBufferResponseWhenDebugIsDisabled() throws IOException {
        // Given: DEBUG logging disabled for the http logger
        final ClientHttpRequest request = aMockedClientHttpRequest();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();
        captureHttpLogger(Level.INFO);

        // When: Intercepting the request
        final ClientHttpResponse response = httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE)
            .intercept(request, aRequestBody(), execution);

        // Then: The original response is returned and its body is not read
        assertThat(response, is(sameInstance(clientHttpResponse)));
        verify(clientHttpResponse, never()).getBody();
    }

    @Test
    @DisplayName("Should send the client span as parent of the call")
    @SuppressWarnings("try")
    void shouldSendClientSpanAsParentOfCall() throws IOException {
        // Given: A filter that exports real spans
        final HttpFilter filter = aFilterWith(anExportingOpenTelemetry());
        final ClientHttpRequest request = aMockedClientHttpRequest();
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();
        final Span callerSpan = aCallerSpan();

        // When: Intercepting a call within an active trace
        try (Scope scope = callerSpan.makeCurrent()) {
            filter.getRequestInterceptor(SERVICE_NAME_VALUE).intercept(request, aRequestBody(), execution);
        }

        // Then: The traceparent sent identifies the client span, in the caller's trace
        verify(spanExporter).export(exportedSpans.capture());
        final SpanData clientSpan = exportedSpans.getValue().iterator().next();
        assertThat(clientSpan.getParentSpanId(), is(TEST_SPAN_ID));
        assertThat(request.getHeaders().get("traceparent"), is(List.of("00-" + TEST_TRACE_ID + "-" + clientSpan.getSpanId() + "-01")));
    }

    @Test
    @DisplayName("Should have the client span current while the call executes")
    @SuppressWarnings("try")
    void shouldHaveClientSpanCurrentWhileCallExecutes() throws IOException {
        // Given: A call that starts a span of its own
        final OpenTelemetry openTelemetry = anExportingOpenTelemetry();
        final ClientHttpRequest request = aMockedClientHttpRequest();
        setupSuccessfulResponse();
        when(execution.execute(any(), any())).thenAnswer(invocation -> {
            openTelemetry.getTracer("test").spanBuilder("inner").startSpan().end();
            return clientHttpResponse;
        });

        // When: Intercepting the call within an active trace
        final Span afterwards;
        final Span callerSpan = aCallerSpan();
        try (Scope scope = callerSpan.makeCurrent()) {
            aFilterWith(openTelemetry).getRequestInterceptor(SERVICE_NAME_VALUE).intercept(request, aRequestBody(), execution);
            afterwards = Span.current();
        }

        // Then: The inner span is a child of the client span
        verify(spanExporter, times(2)).export(exportedSpans.capture());
        final SpanData innerSpan = exportedSpans.getAllValues().getFirst().iterator().next();
        final SpanData clientSpan = exportedSpans.getAllValues().getLast().iterator().next();
        assertThat(innerSpan.getName(), is("inner"));
        assertThat(innerSpan.getParentSpanId(), is(clientSpan.getSpanId()));

        // And: The caller's span is current again
        assertThat(afterwards, is(sameInstance(callerSpan)));
    }

    @Test
    @DisplayName("Should restore the caller's context when the call fails")
    @SuppressWarnings("try")
    void shouldRestoreCallerContextWhenCallFails() throws IOException {
        // Given: A call that fails
        final HttpFilter filter = aFilterWith(anExportingOpenTelemetry());
        final ClientHttpRequest request = aMockedClientHttpRequest();
        final Span callerSpan = aCallerSpan();
        final List<Span> duringCall = new ArrayList<>();
        when(execution.execute(any(), any())).thenAnswer(invocation -> {
            duringCall.add(Span.current());
            throw new IOException("Network error");
        });

        try (Scope scope = callerSpan.makeCurrent()) {
            // When: Intercepting the call within an active trace
            assertThrows(
                IOException.class,
                () -> filter.getRequestInterceptor(SERVICE_NAME_VALUE).intercept(request, aRequestBody(), execution)
            );

            // Then: Another span was current during the call, and the caller's span is current again
            assertThat(duringCall, contains(not(sameInstance(callerSpan))));
            assertThat(Span.current(), is(sameInstance(callerSpan)));
        }
    }

    @Test
    @DisplayName("Should keep secrets in the URL out of the debug log")
    void shouldMaskUrlSecretsWhenLoggingRequest() throws IOException {
        // Given: A URL with user info, a token and a harmless parameter
        final ClientHttpRequest request = aMockedClientHttpRequest();
        when(request.getURI()).thenReturn(URI.create("https://jane:hunter2@example.com/api?token=abc%26def&page=2"));
        when(execution.execute(any(), any())).thenReturn(clientHttpResponse);
        setupSuccessfulResponse();
        final ListAppender<ILoggingEvent> appender = captureHttpLogger(Level.DEBUG);

        // When: Intercepting the request
        httpFilter.getRequestInterceptor(SERVICE_NAME_VALUE).intercept(request, aRequestBody(), execution);

        // Then: Only the harmless parts of the URL are logged
        assertThat(
            appender.list.getFirst().getFormattedMessage(),
            containsString("Request: GET https://example.com/api?token=***&page=2\n")
        );
    }

    private HttpFilter aFilterWith(final OpenTelemetry openTelemetry) {
        final HttpFilter filter = new HttpFilter(
            Optional.of(new SpanManager(openTelemetry.getTracer("test"), openTelemetry, passwordMasker)),
            passwordMasker
        );
        setFieldValue(filter, "responseLength", RESPONSE_LENGTH);
        return filter;
    }

    private OpenTelemetry anExportingOpenTelemetry() {
        when(spanExporter.export(anyCollection())).thenReturn(CompletableResultCode.ofSuccess());
        return OpenTelemetrySdk.builder()
            .setTracerProvider(SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(spanExporter)).build())
            .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
            .build();
    }

    private static Span aCallerSpan() {
        return Span.wrap(SpanContext.create(TEST_TRACE_ID, TEST_SPAN_ID, TraceFlags.getSampled(), TraceState.getDefault()));
    }

    private ListAppender<ILoggingEvent> captureHttpLogger(final Level level) {
        final Logger logger = (Logger) LoggerFactory.getLogger(HttpLogger.class);
        final Level previous = logger.getLevel();
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(level);
        cleanups.add(() -> {
            logger.detachAppender(appender);
            logger.setLevel(previous);
        });
        return appender;
    }

    @AfterEach
    void restoreLoggers() {
        cleanups.forEach(Runnable::run);
        cleanups.clear();
    }

    private void setupSpanMocks() {
        lenient().when(span.getSpanContext()).thenReturn(spanContext);
        lenient().when(spanContext.getSpanId()).thenReturn(TEST_SPAN_ID);
    }

    private void setupPasswordMasker() {
        lenient().when(passwordMasker.maskPasswordsIn(anyString()))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void setupSuccessfulResponse() throws IOException {
        when(clientHttpResponse.getStatusCode()).thenReturn(HttpStatus.OK);
        when(clientHttpResponse.getHeaders()).thenReturn(new HttpHeaders());
        when(clientHttpResponse.getBody()).thenReturn(new ByteArrayInputStream("response".getBytes()));
    }
}
