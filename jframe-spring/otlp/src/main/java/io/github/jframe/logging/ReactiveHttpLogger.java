package io.github.jframe.logging;

import io.github.jframe.logging.ecs.EcsField;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.ClientResponse;

import static io.github.jframe.logging.HttpLogger.logResponse;
import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Utility class for logging HTTP responses in a reactive context.
 */
@Slf4j
@SuppressWarnings("MultipleStringLiterals")
public final class ReactiveHttpLogger {

    private static final String UNREADABLE_BODY = "[ERROR_READING_BODY]";

    private ReactiveHttpLogger() {
        // Utility class, no instantiation
    }

    /**
     * Logs the status code, headers and body of a reactive client response once its body has been read, released or cancelled.
     *
     * <p>The body is not read by this method. The response is returned untouched when logging is disabled.
     *
     * @param response       the ClientResponse to log
     * @param responseLength the maximum number of characters of the body to log, or -1 for all
     * @param passwordMasker the password masker to use for masking sensitive fields
     * @return a Mono that emits the ClientResponse to read the body from
     */
    public static Mono<ClientResponse> logReactiveResponse(final ClientResponse response, final int responseLength,
        final PasswordMasker passwordMasker) {
        if (!HttpLogger.isEnabled()) {
            return Mono.just(response);
        }
        final AtomicBoolean subscribed = new AtomicBoolean();
        return Mono.just(
            response.mutate()
                .body(
                    body -> Flux.defer(
                        () -> subscribed.compareAndSet(false, true) ? logWhenRead(response, body, responseLength, passwordMasker) : body
                    )
                )
                .request(response.request())
                .build()
        );
    }

    private static Flux<DataBuffer> logWhenRead(final ClientResponse response, final Flux<DataBuffer> body, final int responseLength,
        final PasswordMasker passwordMasker) {
        final LoggedBody loggedBody = new LoggedBody(responseLength);
        final AtomicBoolean logged = new AtomicBoolean();
        final Consumer<Supplier<String>> logOnce = text -> {
            if (logged.compareAndSet(false, true)) {
                logBody(response, text, passwordMasker);
            }
        };
        return body
            .doOnNext(loggedBody::append)
            .doOnComplete(() -> logOnce.accept(() -> loggedBody.describe(passwordMasker)))
            .doOnCancel(() -> logOnce.accept(() -> loggedBody.describeCancelled(passwordMasker)))
            .doOnError(throwable -> {
                log.warn("Failed to read response body for logging: {}", throwable.getMessage());
                logOnce.accept(() -> UNREADABLE_BODY);
            });
    }

    private static void logBody(final ClientResponse response, final Supplier<String> body, final PasswordMasker passwordMasker) {
        try {
            withRequestIds(
                response,
                () -> logResponse(
                    response.statusCode(),
                    response.headers().asHttpHeaders(),
                    bodyOrPlaceholder(body),
                    passwordMasker
                )
            );
        } catch (final Exception e) {
            log.warn("Failed to log response: {}", e.getMessage());
        }
    }

    private static String bodyOrPlaceholder(final Supplier<String> body) {
        try {
            return body.get();
        } catch (final Exception e) {
            log.warn("Failed to log response body: {}", e.getMessage());
            return UNREADABLE_BODY;
        }
    }

    private static void withRequestIds(final ClientResponse response, final Runnable logging) {
        final HttpHeaders headers = response.request().getHeaders();
        withField(TX_ID, headers.getFirst(TX_ID_HEADER), () -> withField(REQUEST_ID, headers.getFirst(REQ_ID_HEADER), logging));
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

    /** Keeps the start of a body for logging. Safe to describe from another thread, where a cancel signal can come from. */
    private static final class LoggedBody {

        private static final int MAX_BYTES_PER_CHAR = 3;

        private final ByteArrayOutputStream start = new ByteArrayOutputStream();
        private final int maxLength;
        private final long maxBytes;
        private final AtomicLong size = new AtomicLong();

        /** Keeps one character more than is logged, so an incomplete one at the end is always cut off. */
        private LoggedBody(final int maxLength) {
            this.maxLength = maxLength < 0 ? Integer.MAX_VALUE : maxLength;
            this.maxBytes = (this.maxLength + 1L) * MAX_BYTES_PER_CHAR;
        }

        private void append(final DataBuffer buffer) {
            final int length = (int) Math.min(buffer.readableByteCount(), maxBytes - start.size());
            if (length > 0) {
                final byte[] bytes = new byte[length];
                buffer.toByteBuffer(buffer.readPosition(), ByteBuffer.wrap(bytes), 0, length);
                start.write(bytes, 0, length);
            }
            size.addAndGet(buffer.readableByteCount());
        }

        private String describe(final PasswordMasker passwordMasker) {
            final String text = start.toString(UTF_8);
            return text.length() > maxLength
                ? maskStart(text, passwordMasker) + "... [TRUNCATED: " + size + " bytes]"
                : passwordMasker.maskPasswordsIn(text);
        }

        private String describeCancelled(final PasswordMasker passwordMasker) {
            return maskStart(start.toString(UTF_8), passwordMasker) + "... [CANCELLED: " + size + " bytes read]";
        }

        /** Cuts before masking, so a secret that crosses the limit is masked up to the end. */
        private String maskStart(final String text, final PasswordMasker passwordMasker) {
            int end = Math.min(text.length(), maxLength);
            if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            return passwordMasker.maskPasswordsIn(text.substring(0, end));
        }
    }
}
