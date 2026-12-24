package io.github.jframe.exception.handler;

import io.github.jframe.exception.ApiError;
import io.github.jframe.exception.ApiStatus;
import io.github.jframe.exception.HttpException;
import io.github.jframe.exception.JFrameErrorCode;
import io.github.jframe.exception.core.RateLimitExceededException;
import io.github.jframe.exception.core.ValidationException;
import io.github.jframe.exception.factory.ErrorResponseEntityBuilder;
import io.github.jframe.exception.resource.ErrorResponseResource;
import io.github.jframe.exception.resource.ProblemDetails;
import io.github.jframe.exception.resource.RateLimitErrorResponseResource;
import io.github.jframe.exception.resource.ValidationErrorResponseResource;
import lombok.experimental.UtilityClass;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.Serial;
import java.util.Collections;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.support.WebApplicationContextUtils;

/**
 * Writes Problem Details error responses from servlet filters, e.g. security entry points.
 *
 * <p>Uses the application's JSON mapper and jFrame enrichers when available in the request's servlet context.
 */
@UtilityClass
public class ErrorResponseWriter {

    private static final ObjectMapper FALLBACK_MAPPER = JsonMapper.builder().build();

    /**
     * Writes a Problem Details error response from an {@link ApiError}.
     *
     * @param request  the HTTP request
     * @param response the HTTP response to write to
     * @param apiError the API error containing status, code, and reason
     * @throws IOException if writing to the response fails
     */
    public static void write(
        final HttpServletRequest request,
        final HttpServletResponse response,
        final ApiError apiError) throws IOException {
        write(request, response, new HttpException(apiError));
    }

    /**
     * Writes a Problem Details error response from an {@link HttpException}; the cause is never exposed.
     *
     * <p>A {@link RateLimitExceededException} also sets the rate limit headers.
     *
     * @param request   the HTTP request
     * @param response  the HTTP response to write to
     * @param exception the exception providing status, code and reason
     * @throws IOException if writing to the response fails
     */
    public static void write(
        final HttpServletRequest request,
        final HttpServletResponse response,
        final HttpException exception) throws IOException {
        final ErrorResponseResource fallback = createFallback(exception);
        fallback.setError(new SimpleApiError(exception.getErrorCode(), exception.getErrorReason(), exception.getHttpStatus()));
        render(request, response, exception, HttpStatus.valueOf(exception.getHttpStatus().getStatusCode()), fallback);
    }

    /**
     * Writes a 400 Problem Details response from a {@link ValidationException}, including its violations.
     *
     * @param request   the HTTP request
     * @param response  the HTTP response to write to
     * @param exception the validation exception
     * @throws IOException if writing to the response fails
     */
    public static void write(
        final HttpServletRequest request,
        final HttpServletResponse response,
        final ValidationException exception) throws IOException {
        final ErrorResponseResource fallback = new ValidationErrorResponseResource(exception);
        fallback.setError(JFrameErrorCode.VALIDATION_ERROR);
        render(request, response, exception, HttpStatus.BAD_REQUEST, fallback);
    }

    private static ErrorResponseResource createFallback(final HttpException exception) {
        if (exception instanceof final RateLimitExceededException rateLimitException) {
            final RateLimitErrorResponseResource resource = new RateLimitErrorResponseResource(rateLimitException);
            resource.setLimit(rateLimitException.getLimit());
            resource.setRemaining(rateLimitException.getRemaining());
            resource.setResetDate(rateLimitException.getResetDate());
            return resource;
        }
        return new ErrorResponseResource();
    }

    /** Builds the body via jFrame's builder when available, otherwise uses {@code fallback}. */
    private static void render(
        final HttpServletRequest request,
        final HttpServletResponse response,
        final Throwable exception,
        final HttpStatus status,
        final ErrorResponseResource fallback) throws IOException {
        final WebApplicationContext context = WebApplicationContextUtils.getWebApplicationContext(request.getServletContext());
        final ErrorResponseEntityBuilder builder =
            context == null ? null : context.getBeanProvider(ErrorResponseEntityBuilder.class).getIfAvailable();
        final ObjectMapper mapper =
            context == null ? FALLBACK_MAPPER : context.getBeanProvider(ObjectMapper.class).getIfAvailable(() -> FALLBACK_MAPPER);

        final ErrorResponseResource resource;
        if (builder == null) {
            resource = fallback;
            ProblemDetails.apply(resource, status.value(), request.getRequestURI(), null);
        } else {
            resource = builder.buildErrorResponseBody(exception, status, new ServletWebRequest(request, response));
        }

        response.setStatus(status.value());
        if (exception instanceof final RateLimitExceededException rateLimitException) {
            RateLimitHeaders.of(rateLimitException).toSingleValueMap().forEach(response::setHeader);
        }
        final String accept = String.join(",", Collections.list(request.getHeaders(HttpHeaders.ACCEPT)));
        response.setContentType(ProblemDetails.negotiateMediaType(accept.isEmpty() ? null : accept));
        mapper.writeValue(response.getOutputStream(), resource);
    }

    /** {@link ApiError} built from loose values. */
    private static final class SimpleApiError implements ApiError {

        @Serial
        private static final long serialVersionUID = 1L;

        private final String errorCode;
        private final String reason;
        private final ApiStatus httpStatus;

        private SimpleApiError(final String errorCode, final String reason, final ApiStatus httpStatus) {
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
}
