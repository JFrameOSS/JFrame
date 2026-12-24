package io.github.jframe.logging;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpHeaderMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;

import static io.github.jframe.logging.ecs.EcsFieldNames.*;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.REQUEST_PREFIX;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.RESPONSE_PREFIX;
import static io.github.jframe.util.constants.Constants.Headers.*;
import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * Utility class for logging HTTP requests and responses.
 */
@Slf4j
@SuppressWarnings("MultipleStringLiterals")
public final class HttpLogger {

    private HttpLogger() {
        // Utility class, no instantiation
    }

    /**
     * Returns whether request/response logging is enabled.
     *
     * @return {@code true} if DEBUG is enabled for this logger
     */
    public static boolean isEnabled() {
        return log.isDebugEnabled();
    }

    /**
     * Logs the details of an HTTP response, including status code, headers, and body for a non-reactive context.
     *
     * @param statusCode     the HTTP status code of the response
     * @param headers        the HTTP headers of the response
     * @param body           the body of the response, can be null or empty
     * @param passwordMasker the password masker to use for masking sensitive headers
     */
    public static void logResponse(final HttpStatusCode statusCode, final HttpHeaders headers, final String body,
        final PasswordMasker passwordMasker) {
        if (!log.isDebugEnabled()) {
            return;
        }

        final StringBuilder message = new StringBuilder();
        message.append(RESPONSE_PREFIX).append('\n');
        message.append("Status: ").append(statusCode).append('\n');
        message.append("Headers:\n");

        appendTraceHeaders(message);
        appendHeaders(message, headers, passwordMasker);
        appendBodyIfPresent(message, body);

        message.setLength(message.length() - 1);
        log.debug(message.toString());
    }

    /**
     * Logs the details of an HTTP request, including method, URI, headers, and body for a non-reactive context.
     *
     * @param method         the HTTP method of the request (e.g., GET, POST)
     * @param uri            the URI of the request
     * @param headers        the HTTP headers of the request
     * @param passwordMasker the password masker to use for masking the URI and sensitive headers
     */
    public static void logRequest(final HttpMethod method, final URI uri, final HttpHeaders headers,
        final PasswordMasker passwordMasker) {
        if (!log.isDebugEnabled()) {
            return;
        }

        final StringBuilder message = new StringBuilder();
        message.append(REQUEST_PREFIX).append('\n');
        message.append("Request: ").append(method).append(' ').append(HttpUriMasker.mask(uri, passwordMasker)).append('\n');
        message.append("Headers:\n");
        appendHeaders(message, headers, passwordMasker);

        message.setLength(message.length() - 1);
        log.debug(message.toString());
    }

    private static void appendHeaders(final StringBuilder builder, final HttpHeaders headers, final PasswordMasker passwordMasker) {
        headers.forEach(
            (key, values) -> builder.append('\t')
                .append(key)
                .append(": ")
                .append(HttpHeaderMasker.mask(key, String.join(", ", values), passwordMasker))
                .append('\n')
        );
    }

    private static void appendBodyIfPresent(final StringBuilder builder, final String body) {
        if (isBlank(body)) {
            return;
        }

        builder.append("Body:\n");
        body.lines().forEach(line -> builder.append('\t').append(line).append('\n'));
    }

    private static void appendTraceHeaders(final StringBuilder builder) {
        builder.append('\t').append(TX_ID_HEADER).append(": ").append(EcsFields.get(TX_ID)).append('\n');
        builder.append('\t').append(REQ_ID_HEADER).append(": ").append(EcsFields.get(REQUEST_ID)).append('\n');
    }
}
