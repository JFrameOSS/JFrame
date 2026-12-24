package io.github.jframe.tracing.enricher;

import io.github.jframe.exception.enricher.ErrorResponseEnricher;
import io.github.jframe.exception.resource.ErrorResponseResource;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import io.github.jframe.security.AuthenticationConstants;
import io.github.jframe.tracing.SpanExceptionRecorder;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.quarkus.arc.properties.IfBuildProperty;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;

import static io.github.jframe.logging.ecs.EcsFieldNames.*;

/**
 * CDI enricher that augments error responses with OpenTelemetry trace and span IDs,
 * and enriches the current span with error details and HTTP request metadata.
 *
 * <p>When the current span is recording, this enricher:
 * <ul>
 * <li>Sets the {@code traceId} and {@code spanId} fields on the error response resource</li>
 * <li>Marks the span status as {@link StatusCode#ERROR} and records the exception via
 * {@code span.recordException()}</li>
 * <li>Attaches HTTP metadata attributes (URI, query without credentials, method, status code, content type, etc.)</li>
 * <li>Attaches correlation IDs from MDC (transaction ID, request ID)</li>
 * <li>Attaches the authenticated subject from the security context</li>
 * </ul>
 *
 * <p>If the current span is not recording (e.g. no tracing backend configured), no enrichment
 * is performed and the method returns immediately.
 */
@IfBuildProperty(
    name = "jframe.exception.enabled",
    stringValue = "true",
    enableIfMissing = true
)
@Priority(ErrorResponseEnricher.BUILT_IN_PRIORITY)
@ApplicationScoped
public class TracingEnricher implements ErrorResponseEnricher {

    @Inject
    private PasswordMasker passwordMasker;

    /**
     * No-arg constructor required by CDI.
     */
    public TracingEnricher() {
        // CDI proxy constructor
    }

    @Override
    public void doEnrich(
        final ErrorResponseResource resource,
        final Throwable throwable,
        final ContainerRequestContext requestContext,
        final int statusCode) {

        final Span currentSpan = Span.current();
        if (!currentSpan.isRecording()) {
            return;
        }

        resource.setTraceId(currentSpan.getSpanContext().getTraceId());
        resource.setSpanId(currentSpan.getSpanContext().getSpanId());

        SpanExceptionRecorder.recordException(currentSpan, throwable, passwordMasker);
        currentSpan.setStatus(StatusCode.ERROR);
        currentSpan.setAttribute(SPAN_HTTP_REMOTE_USER.getKey(), EcsFields.getOrDefault(USER_NAME, AuthenticationConstants.ANONYMOUS));
        final String txId = EcsFields.get(TX_ID);
        if (txId != null && !txId.isBlank()) {
            currentSpan.setAttribute(SPAN_HTTP_TRANSACTION_ID.getKey(), txId);
        }
        final String requestId = EcsFields.get(REQUEST_ID);
        if (requestId != null && !requestId.isBlank()) {
            currentSpan.setAttribute(SPAN_HTTP_REQUEST_ID.getKey(), requestId);
        }
        currentSpan.setAttribute(SPAN_HTTP_URI.getKey(), requestContext.getUriInfo().getRequestUri().getPath());
        final String query = HttpUriMasker.maskQuery(requestContext.getUriInfo().getRequestUri().getRawQuery(), passwordMasker);
        currentSpan.setAttribute(SPAN_HTTP_QUERY.getKey(), query != null ? query : "");
        currentSpan.setAttribute(SPAN_HTTP_METHOD.getKey(), requestContext.getMethod());
        currentSpan.setAttribute(SPAN_HTTP_STATUS_CODE.getKey(), statusCode);
        final jakarta.ws.rs.core.MediaType mediaType = requestContext.getMediaType();
        if (mediaType != null) {
            currentSpan.setAttribute(SPAN_HTTP_CONTENT_TYPE.getKey(), mediaType.getType() + "/" + mediaType.getSubtype());
        }
        currentSpan.setAttribute(SPAN_HTTP_CONTENT_LENGTH.getKey(), requestContext.getLength());
    }
}
