package io.github.jframe.tracing.enricher;

import io.github.jframe.exception.resource.ErrorResponseResource;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.security.QuarkusAuthenticationUtil;
import io.github.support.RecordedSpans;
import io.github.support.UnitTest;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;

import java.net.URI;
import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.UriInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;

import static io.github.jframe.logging.ecs.EcsFieldNames.*;
import static io.github.support.RecordedSpans.MESSAGE;
import static io.github.support.RecordedSpans.STACK_TRACE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TracingEnricher}.
 *
 * <p>Verifies the CDI enricher sets trace/span IDs on error resources and enriches
 * the current OpenTelemetry span with error details and HTTP metadata when recording.
 * When the span is not recording, no enrichment is performed.
 */
@DisplayName("Unit Test - Tracing Enricher")
public class TracingEnricherTest extends UnitTest {

    // ======================== CONSTANTS ========================

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "00f067aa0ba902b7";
    private static final String REMOTE_USER = "john.doe";
    private static final String TRANSACTION_ID = "tx-abc-123";
    private static final String REQUEST_ID_VALUE = "req-xyz-456";
    private static final String REQUEST_URI_PATH = "/api/v1/users";
    private static final String REQUEST_QUERY = "page=1&size=10";
    private static final String HTTP_METHOD_VALUE = "GET";
    private static final String CONTENT_TYPE_VALUE = "application/json";
    private static final int CONTENT_LENGTH_VALUE = 256;
    private static final int STATUS_CODE_VALUE = 500;

    // ======================== FIXTURES ========================

    @Mock
    private Span span;

    @Mock
    private SpanContext spanContext;

    @Mock
    private QuarkusAuthenticationUtil authUtil;

    @Spy
    private PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));

    @InjectMocks
    private TracingEnricher enricher;

    @Override
    @BeforeEach
    public void setUp() {
        // Default span setup: recording with valid context
        when(span.isRecording()).thenReturn(true);
        when(span.getSpanContext()).thenReturn(spanContext);
        when(spanContext.getTraceId()).thenReturn(TRACE_ID);
        when(spanContext.getSpanId()).thenReturn(SPAN_ID);

        // Default span attribute chaining (returns self for fluent API)
        when(
            span.setAttribute(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString()
            )
        ).thenReturn(span);
        when(
            span.setAttribute(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyBoolean()
            )
        ).thenReturn(span);
        when(
            span.setAttribute(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt()
            )
        ).thenReturn(span);
        when(span.setStatus(org.mockito.ArgumentMatchers.any(StatusCode.class))).thenReturn(span);

        // Default auth: known user
        EcsFields.tag(USER_NAME, REMOTE_USER);
    }

    @AfterEach
    public void clearEcsFields() {
        // Clean up MDC ThreadLocal to prevent cross-test pollution
        EcsFields.clear();
    }

    // ======================== FACTORY METHODS ========================

    private ContainerRequestContext aRequestContext() throws Exception {
        final ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        final UriInfo uriInfo = mock(UriInfo.class);
        final URI requestUri = new URI(REQUEST_URI_PATH + "?" + REQUEST_QUERY);

        when(requestContext.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getRequestUri()).thenReturn(requestUri);
        when(requestContext.getMethod()).thenReturn(HTTP_METHOD_VALUE);
        when(requestContext.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(requestContext.getLength()).thenReturn(CONTENT_LENGTH_VALUE);

        return requestContext;
    }

    private ContainerRequestContext aRequestContextWithQuery(final String query) throws Exception {
        final ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        final UriInfo uriInfo = mock(UriInfo.class);
        final URI requestUri = query != null
            ? new URI(REQUEST_URI_PATH + "?" + query)
            : new URI(REQUEST_URI_PATH);

        when(requestContext.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getRequestUri()).thenReturn(requestUri);
        when(requestContext.getMethod()).thenReturn(HTTP_METHOD_VALUE);
        when(requestContext.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(requestContext.getLength()).thenReturn(CONTENT_LENGTH_VALUE);

        return requestContext;
    }

    // ======================== TEST 1: TRACE/SPAN ID SET ON RESOURCE ========================

    @Test
    @DisplayName("Should set traceId and spanId on resource when span is recording")
    public void shouldSetTraceIdAndSpanIdOnResourceWhenSpanIsRecording() throws Exception {
        // Given: A recording span with a valid span context
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException("test error");
        final ContainerRequestContext requestContext = aRequestContext();
        EcsFields.tag(TX_ID, TRANSACTION_ID);
        EcsFields.tag(REQUEST_ID, REQUEST_ID_VALUE);

        // When: doEnrich is called with the recording span active
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: The resource's traceId and spanId are set from the span context
        assertThat(resource.getTraceId(), is(notNullValue()));
        assertThat(resource.getTraceId(), is(equalTo(TRACE_ID)));
        assertThat(resource.getSpanId(), is(notNullValue()));
        assertThat(resource.getSpanId(), is(equalTo(SPAN_ID)));
    }

    // ======================== TEST 2: SPAN ENRICHED WITH ERROR DETAILS ========================

    @Test
    @DisplayName("Should record exception and set error status when span is recording")
    public void shouldRecordExceptionAndSetErrorStatusWhenSpanIsRecording() throws Exception {
        // Given: A recording span and a RuntimeException
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException("test error");
        final ContainerRequestContext requestContext = aRequestContext();
        EcsFields.tag(TX_ID, TRANSACTION_ID);
        EcsFields.tag(REQUEST_ID, REQUEST_ID_VALUE);

        // When: doEnrich is called
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: Span records the exception via OTEL API and sets ERROR status
        verify(span).setStatus(StatusCode.ERROR);
        verify(span).recordException(eq(throwable), any(Attributes.class));
        verify(span).setAttribute(SPAN_HTTP_URI.getKey(), REQUEST_URI_PATH);
        verify(span).setAttribute(SPAN_HTTP_METHOD.getKey(), HTTP_METHOD_VALUE);
        verify(span).setAttribute(SPAN_HTTP_STATUS_CODE.getKey(), STATUS_CODE_VALUE);
    }

    // ======================== TEST 3: SPAN ENRICHED WITH HTTP METADATA ========================

    @Test
    @DisplayName("Should enrich span with all HTTP metadata when span is recording")
    public void shouldEnrichSpanWithHttpMetadataWhenSpanIsRecording() throws Exception {
        // Given: A recording span, known user, correlation IDs in MDC, and a full request context
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException("test error");
        final ContainerRequestContext requestContext = aRequestContext();
        EcsFields.tag(TX_ID, TRANSACTION_ID);
        EcsFields.tag(REQUEST_ID, REQUEST_ID_VALUE);

        // When: doEnrich is called
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: Span receives all HTTP metadata attributes
        verify(span).setAttribute(SPAN_HTTP_REMOTE_USER.getKey(), REMOTE_USER);
        verify(span).setAttribute(SPAN_HTTP_TRANSACTION_ID.getKey(), TRANSACTION_ID);
        verify(span).setAttribute(SPAN_HTTP_REQUEST_ID.getKey(), REQUEST_ID_VALUE);
        verify(span).setAttribute(SPAN_HTTP_URI.getKey(), REQUEST_URI_PATH);
        verify(span).setAttribute(SPAN_HTTP_QUERY.getKey(), REQUEST_QUERY);
        verify(span).setAttribute(SPAN_HTTP_METHOD.getKey(), HTTP_METHOD_VALUE);
        verify(span).setAttribute(SPAN_HTTP_STATUS_CODE.getKey(), STATUS_CODE_VALUE);
        verify(span).setAttribute(SPAN_HTTP_CONTENT_TYPE.getKey(), CONTENT_TYPE_VALUE);
        verify(span).setAttribute(SPAN_HTTP_CONTENT_LENGTH.getKey(), CONTENT_LENGTH_VALUE);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        {
            "access_token=secret&page=1, access_token=***&page=1",
            "password=se%26cret&page=1, password=***&page=1",
            "name=a%26b&page=1, name=a%26b&page=1",
            ", ''"
        }
    )
    @DisplayName("Should set raw query on span with only credentials masked")
    public void shouldSetRawQueryOnSpanWithOnlyCredentialsMasked(final String query, final String expected) throws Exception {
        // Given: A recording span and a request with the query
        final ContainerRequestContext requestContext = aRequestContextWithQuery(query);

        // When: doEnrich is called
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(new ErrorResponseResource(), new RuntimeException("test error"), requestContext, STATUS_CODE_VALUE);
        }

        // Then: Credentials are masked, other parameters stay as sent
        verify(span).setAttribute(SPAN_HTTP_QUERY.getKey(), expected);
    }

    @Test
    @DisplayName("Should not set user info on span when the request URL contains it")
    public void shouldNotSetUserInfoOnSpanWhenRequestUrlContainsIt() throws Exception {
        // Given: A request URL with user info
        final ContainerRequestContext requestContext = aRequestContext();
        final URI requestUri = URI.create("https://user:secret-pass@api.example.com" + REQUEST_URI_PATH);
        when(requestContext.getUriInfo().getRequestUri()).thenReturn(requestUri);

        // When: doEnrich is called
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(new ErrorResponseResource(), new RuntimeException("test error"), requestContext, STATUS_CODE_VALUE);
        }

        // Then: Only the path is set and no attribute holds the user info
        verify(span).setAttribute(SPAN_HTTP_URI.getKey(), REQUEST_URI_PATH);
        verify(span, never()).setAttribute(any(String.class), contains("secret-pass"));
    }

    // ======================== TEST 4: NON-RECORDING SPAN → NO ENRICHMENT ========================

    @Test
    @DisplayName("Should not enrich resource when span is not recording")
    public void shouldNotEnrichResourceWhenSpanIsNotRecording() throws Exception {
        // Given: A non-recording span (e.g. NOOP span when no tracing backend is configured)
        when(span.isRecording()).thenReturn(false);
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException("test error");
        final ContainerRequestContext requestContext = aRequestContext();

        // When: doEnrich is called with a non-recording span
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: Resource traceId and spanId remain null — no enrichment performed
        assertThat(resource.getTraceId(), is(nullValue()));
        assertThat(resource.getSpanId(), is(nullValue()));

        // And: No setAttribute calls are made on the span
        verify(span, never()).setAttribute(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString()
        );
        verify(span, never()).setAttribute(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyBoolean()
        );
        verify(span, never()).setAttribute(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyInt()
        );
        verify(span, never()).setStatus(org.mockito.ArgumentMatchers.any(StatusCode.class));
    }

    // ======================== TEST 5: @ApplicationScoped ANNOTATION ========================

    @Test
    @DisplayName("Should be annotated as @ApplicationScoped for CDI auto-discovery")
    public void shouldBeAnnotatedAsApplicationScoped() {
        // Given: The TracingEnricher class under test

        // When: Checking its declared annotations via reflection
        final ApplicationScoped annotation = TracingEnricher.class.getAnnotation(ApplicationScoped.class);

        // Then: @ApplicationScoped is present
        assertThat(annotation, is(notNullValue()));
    }

    // ======================== EDGE CASES ========================

    @Test
    @DisplayName("Should keep URL secrets in the exception off the span")
    @SuppressWarnings("try")
    public void shouldMaskUrlSecretsInRecordedException() throws Exception {
        // Given: A real span and an exception with a secret in its message
        final RecordedSpans spans = new RecordedSpans();
        final Span realSpan = spans.tracer().spanBuilder("request").startSpan();
        final Throwable throwable = new IllegalStateException("GET http://h?token=abc123 failed");

        // When: Enriching the error response
        try (Scope scope = realSpan.makeCurrent()) {
            enricher.doEnrich(new ErrorResponseResource(), throwable, aRequestContext(), STATUS_CODE_VALUE);
        }
        realSpan.end();

        // Then: The exported exception is masked
        assertThat(spans.theExceptionEvent().get(MESSAGE), is("GET http://h?token=*** failed"));
        assertThat(spans.theExceptionEvent().get(STACK_TRACE), not(containsString("abc123")));
    }

    @Test
    @DisplayName("Should record exception with null message without NPE")
    public void shouldRecordExceptionWithNullMessageWithoutNpe() throws Exception {
        // Given: A throwable whose getMessage() returns null
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException((String) null);
        final ContainerRequestContext requestContext = aRequestContext();
        EcsFields.tag(TX_ID, TRANSACTION_ID);
        EcsFields.tag(REQUEST_ID, REQUEST_ID_VALUE);

        // When: doEnrich is called — should not throw NPE
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: Span records the exception via OTEL API and sets ERROR status even with null message
        verify(span).recordException(eq(throwable), any(Attributes.class));
        verify(span).setStatus(StatusCode.ERROR);
    }

    @Test
    @DisplayName("Should skip setAttribute for TX_ID and REQUEST_ID when MDC values are null")
    public void shouldSkipSetAttributeForTxIdAndRequestIdWhenMdcValuesAreNull() throws Exception {
        // Given: No TX_ID or REQUEST_ID in MDC (clean MDC, not tagged)
        final ErrorResponseResource resource = new ErrorResponseResource();
        final Throwable throwable = new RuntimeException("test error");
        final ContainerRequestContext requestContext = aRequestContext();
        // EcsFields MDC is clean — TX_ID and REQUEST_ID return null

        // When: doEnrich is called with a recording span
        try (MockedStatic<Span> spanStatic = mockStatic(Span.class)) {
            spanStatic.when(Span::current).thenReturn(span);

            enricher.doEnrich(resource, throwable, requestContext, STATUS_CODE_VALUE);
        }

        // Then: Span does NOT receive TX_ID or REQUEST_ID attributes (null values would cause NPE in OTel SDK)
        verify(span, never()).setAttribute(eq(SPAN_HTTP_TRANSACTION_ID.getKey()), any(String.class));
        verify(span, never()).setAttribute(eq(SPAN_HTTP_REQUEST_ID.getKey()), any(String.class));
    }
}
