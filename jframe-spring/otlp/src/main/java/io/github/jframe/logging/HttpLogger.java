package io.github.jframe.logging;

import io.github.jframe.logging.ecs.EcsField;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpHeaderMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;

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
     * Logs the status code, headers and body of a blocking client response once its body has been read or the response is closed.
     *
     * <p>The body is not read by this method. The response is returned untouched when logging is disabled.
     *
     * @param response       the response to log
     * @param responseLength the maximum number of characters of the body to log, or -1 for all
     * @param passwordMasker the password masker to use for masking sensitive fields
     * @return the response to read the body from
     */
    public static ClientHttpResponse logResponseWhenRead(final ClientHttpResponse response, final int responseLength,
        final PasswordMasker passwordMasker) {
        return isEnabled() ? new LoggingClientHttpResponse(response, responseLength, passwordMasker) : response;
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

    /** Runs logging with the ids of the call, which can differ from those of the current thread. */
    static void withRequestIds(final String transactionId, final String requestId, final Runnable logging) {
        withField(TX_ID, transactionId, () -> withField(REQUEST_ID, requestId, logging));
    }

    private static void withField(final EcsField field, final String value, final Runnable logging) {
        final String previous = EcsFields.get(field);
        EcsFields.tag(field, value);
        try {
            logging.run();
        } finally {
            EcsFields.tag(field, previous);
        }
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
