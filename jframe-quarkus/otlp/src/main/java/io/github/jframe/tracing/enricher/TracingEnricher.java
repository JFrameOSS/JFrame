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
import jakarta.ws.rs.core.MediaType;

import static io.github.jframe.logging.ecs.EcsFieldNames.*;

/**
 * Adds trace and span IDs to error responses and records the error on the current span.
 *
 * <p>Does nothing when the span is not recording.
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
        setAttributeIfPresent(currentSpan, SPAN_HTTP_TRANSACTION_ID.getKey(), EcsFields.get(TX_ID));
        setAttributeIfPresent(currentSpan, SPAN_HTTP_REQUEST_ID.getKey(), EcsFields.get(REQUEST_ID));
        currentSpan.setAttribute(SPAN_HTTP_URI.getKey(), requestContext.getUriInfo().getRequestUri().getPath());
        final String query = HttpUriMasker.maskQuery(requestContext.getUriInfo().getRequestUri().getRawQuery(), passwordMasker);
        currentSpan.setAttribute(SPAN_HTTP_QUERY.getKey(), query != null ? query : "");
        currentSpan.setAttribute(SPAN_HTTP_METHOD.getKey(), requestContext.getMethod());
        currentSpan.setAttribute(SPAN_HTTP_STATUS_CODE.getKey(), statusCode);
        final MediaType mediaType = requestContext.getMediaType();
        if (mediaType != null) {
            currentSpan.setAttribute(SPAN_HTTP_CONTENT_TYPE.getKey(), mediaType.getType() + "/" + mediaType.getSubtype());
        }
        currentSpan.setAttribute(SPAN_HTTP_CONTENT_LENGTH.getKey(), requestContext.getLength());
    }

    private static void setAttributeIfPresent(final Span span, final String key, final String value) {
        if (value != null && !value.isBlank()) {
            span.setAttribute(key, value);
        }
    }
}
