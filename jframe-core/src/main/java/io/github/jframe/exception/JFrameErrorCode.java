package io.github.jframe.exception;

import java.util.Arrays;
import java.util.Optional;

/**
 * Standard JFrame error codes implementing {@link ApiError}.
 *
 * <p>These codes represent common error situations within the JFrame framework and are
 * intended to be used as the {@link ApiError} argument when constructing {@link HttpException}
 * subclasses.
 */
public enum JFrameErrorCode implements ApiError {

    BAD_REQUEST(ApiStatus.BAD_REQUEST),
    UNAUTHORIZED(ApiStatus.UNAUTHORIZED),
    FORBIDDEN(ApiStatus.FORBIDDEN),
    NOT_FOUND(ApiStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(ApiStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE(ApiStatus.NOT_ACCEPTABLE),
    UNSUPPORTED_MEDIA_TYPE(ApiStatus.UNSUPPORTED_MEDIA_TYPE),
    RATE_LIMIT_EXCEEDED("RATE_LIMIT_EXCEEDED", "Rate limit exceeded", ApiStatus.TOO_MANY_REQUESTS),
    VALIDATION_ERROR("VALIDATION_ERROR", "Validation failed", ApiStatus.BAD_REQUEST),
    INTERNAL_SERVER_ERROR(
        "INTERNAL_SERVER_ERROR",
        "Internal server error",
        ApiStatus.INTERNAL_SERVER_ERROR
    ),
    HTTP_ERROR("HTTP_ERROR", "HTTP error", ApiStatus.BAD_REQUEST),
    INVALID_SORT("INVALID_SORT", "Invalid sort field or direction", ApiStatus.BAD_REQUEST),
    INVALID_SEARCH("INVALID_SEARCH", "Invalid search field or value", ApiStatus.BAD_REQUEST),
    INVALID_PAGE("INVALID_PAGE", "Invalid page number or size", ApiStatus.BAD_REQUEST);

    private final String errorCode;
    private final String reason;
    private final ApiStatus httpStatus;

    /** Status-derived code: name of the status, reason phrase as reason. */
    JFrameErrorCode(final ApiStatus httpStatus) {
        this(httpStatus.name(), httpStatus.getReasonPhrase(), httpStatus);
    }

    JFrameErrorCode(final String errorCode, final String reason, final ApiStatus httpStatus) {
        this.errorCode = errorCode;
        this.reason = reason;
        this.httpStatus = httpStatus;
    }

    /**
     * Returns the status-derived code for the status.
     *
     * @param status the HTTP status code
     * @return the matching code, or empty when none is status-derived
     */
    public static Optional<JFrameErrorCode> forStatus(final int status) {
        return Arrays.stream(values())
            .filter(code -> code.name().equals(code.httpStatus.name()) && code.httpStatus.getStatusCode() == status)
            .findFirst();
    }

    @Override
    public String getErrorCode() {
        return errorCode;
    }

    @Override
    public String getReason() {
        return reason;
    }

    @Override
    public ApiStatus getHttpStatus() {
        return httpStatus;
    }
}
