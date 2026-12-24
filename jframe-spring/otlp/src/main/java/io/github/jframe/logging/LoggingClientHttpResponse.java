package io.github.jframe.logging;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;

import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;

/**
 * Passes a response through and logs it once, when its body has been read, reading fails, or it is closed.
 */
@Slf4j
class LoggingClientHttpResponse implements ClientHttpResponse {

    private final ClientHttpResponse original;
    private final int responseLength;
    private final PasswordMasker passwordMasker;
    private final String transactionId = EcsFields.get(TX_ID);
    private final String requestId = EcsFields.get(REQUEST_ID);
    private final AtomicBoolean logged = new AtomicBoolean();

    private LoggedBody loggedBody;
    private LoggingInputStream body;

    /** Captures the ids of the current call, so call this on its thread. */
    LoggingClientHttpResponse(final ClientHttpResponse original, final int responseLength, final PasswordMasker passwordMasker) {
        this.original = original;
        this.responseLength = responseLength;
        this.passwordMasker = passwordMasker;
        this.loggedBody = new LoggedBody(responseLength);
    }

    @Override
    public HttpStatusCode getStatusCode() throws IOException {
        return original.getStatusCode();
    }

    @Override
    public String getStatusText() throws IOException {
        return original.getStatusText();
    }

    @Override
    public HttpHeaders getHeaders() {
        return original.getHeaders();
    }

    /** Starts over when the original gives a new stream, because its body is repeatable then. */
    @Override
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    public InputStream getBody() throws IOException {
        final InputStream source;
        try {
            source = original.getBody();
        } catch (final IOException e) {
            logUnreadable(e);
            throw e;
        }
        if (body == null || body.source != source) {
            loggedBody = new LoggedBody(responseLength);
            body = new LoggingInputStream(source, loggedBody);
        }
        return body;
    }

    @Override
    public void close() {
        logClosed();
        original.close();
    }

    private void logClosed() {
        logOnce(() -> isComplete() ? loggedBody.describe(passwordMasker) : loggedBody.describeCancelled(passwordMasker));
    }

    private void logUnreadable(final Exception exception) {
        log.warn("Failed to read response body for logging: {}", HttpUriMasker.maskText(exception.getMessage(), passwordMasker));
        logOnce(() -> LoggedBody.UNREADABLE);
    }

    private void logOnce(final Callable<String> text) {
        if (!logged.compareAndSet(false, true)) {
            return;
        }
        try {
            final String bodyText = LoggedBody.textOrPlaceholder(text, passwordMasker, log);
            final HttpStatusCode status = original.getStatusCode();
            HttpLogger.withRequestIds(
                transactionId,
                requestId,
                () -> HttpLogger.logResponse(status, original.getHeaders(), bodyText, passwordMasker)
            );
        } catch (final Exception e) {
            log.warn("Failed to log response: {}", HttpUriMasker.maskText(e.getMessage(), passwordMasker));
        }
    }

    /** Callers may stop at the content length, or not read at all when the status excludes a body. */
    private boolean isComplete() throws IOException {
        final HttpStatusCode status = original.getStatusCode();
        return loggedBody.bytesRead() == original.getHeaders().getContentLength()
            || status.isSameCodeAs(HttpStatus.NO_CONTENT)
            || status.isSameCodeAs(HttpStatus.NOT_MODIFIED);
    }

    /** The inherited bulk reads and skip all go through {@link #read(byte[], int, int)}. */
    @RequiredArgsConstructor
    private final class LoggingInputStream extends InputStream {

        private final InputStream source;
        private final LoggedBody target;

        @Override
        public int read() throws IOException {
            final byte[] single = new byte[1];
            return read(single, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(single[0]);
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            final int count;
            try {
                count = source.read(bytes, offset, length);
            } catch (final IOException e) {
                logUnreadable(e);
                throw e;
            }
            if (count < 0) {
                logOnce(() -> target.describe(passwordMasker));
            } else if (!logged.get()) {
                target.append(bytes, offset, count);
            }
            return count;
        }

        @Override
        public int available() throws IOException {
            return source.available();
        }

        @Override
        public void close() throws IOException {
            logClosed();
            source.close();
        }
    }
}
