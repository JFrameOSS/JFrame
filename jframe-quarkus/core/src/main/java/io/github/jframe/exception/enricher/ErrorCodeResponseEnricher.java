package io.github.jframe.exception.enricher;

import io.github.jframe.exception.ApiStatus;
import io.github.jframe.exception.HttpException;
import io.github.jframe.exception.JFrameErrorCode;
import io.github.jframe.exception.core.ValidationException;
import io.github.jframe.exception.resource.ErrorResponseResource;
import io.quarkus.arc.properties.IfBuildProperty;

import java.util.Map;
import java.util.Optional;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.container.ContainerRequestContext;

/**
 * Sets {@code errorCode} and {@code detail}; never exposes exception messages for 5xx.
 */
@IfBuildProperty(
    name = "jframe.exception.enabled",
    stringValue = "true",
    enableIfMissing = true
)
@Priority(ErrorResponseEnricher.BUILT_IN_PRIORITY)
@ApplicationScoped
public class ErrorCodeResponseEnricher implements ErrorResponseEnricher {

    private static final int SERVER_ERROR = 500;

    /** 4xx statuses that Spring names differently from {@link ApiStatus}, or that {@link ApiStatus} lacks. */
    private static final Map<Integer, StatusError> SPRING_ERRORS = Map.ofEntries(
        Map.entry(413, new StatusError("CONTENT_TOO_LARGE", "Content Too Large")),
        Map.entry(414, new StatusError("URI_TOO_LONG", "URI Too Long")),
        Map.entry(416, new StatusError("REQUESTED_RANGE_NOT_SATISFIABLE", "Requested range not satisfiable")),
        Map.entry(418, new StatusError("I_AM_A_TEAPOT", "I'm a teapot")),
        Map.entry(421, new StatusError("MISDIRECTED_REQUEST", "Misdirected Request")),
        Map.entry(423, new StatusError("LOCKED", "Locked")),
        Map.entry(424, new StatusError("FAILED_DEPENDENCY", "Failed Dependency")),
        Map.entry(425, new StatusError("TOO_EARLY", "Too Early")),
        Map.entry(426, new StatusError("UPGRADE_REQUIRED", "Upgrade Required"))
    );

    @Override
    public void doEnrich(
        final ErrorResponseResource resource,
        final Throwable throwable,
        final ContainerRequestContext requestContext,
        final int statusCode) {
        if (throwable instanceof final HttpException http) {
            resource.setErrorCode(http.getErrorCode());
            resource.setDetail(http.getErrorReason());
        } else if (throwable instanceof ValidationException || throwable instanceof ConstraintViolationException) {
            resource.setError(JFrameErrorCode.VALIDATION_ERROR);
        } else if (statusCode >= SERVER_ERROR) {
            resource.setError(JFrameErrorCode.INTERNAL_SERVER_ERROR);
        } else {
            setStatusError(resource, statusCode);
        }
    }

    private static void setStatusError(final ErrorResponseResource resource, final int statusCode) {
        final StatusError springError = SPRING_ERRORS.get(statusCode);
        if (springError != null) {
            resource.setErrorCode(springError.errorCode());
            resource.setDetail(springError.detail());
            return;
        }
        final Optional<ApiStatus> status = ApiStatus.fromStatusCode(statusCode);
        resource.setErrorCode(status.map(ApiStatus::name).orElse(String.valueOf(statusCode)));
        resource.setDetail(status.map(ApiStatus::getReasonPhrase).orElse(null));
    }

    private record StatusError(String errorCode, String detail) {
    }
}
