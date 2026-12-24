package io.github.support.fixtures;

import io.github.jframe.exception.ApiError;
import io.github.jframe.exception.ApiStatus;

/** Test implementation of {@link ApiError}. */
public class TestApiError implements ApiError {

    private final String errorCode;
    private final String reason;
    private final ApiStatus httpStatus;

    public TestApiError(final String errorCode, final String reason, final ApiStatus httpStatus) {
        this.errorCode = errorCode;
        this.reason = reason;
        this.httpStatus = httpStatus;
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
