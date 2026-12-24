package io.github.jframe.logging;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.ClientResponse;

import static io.github.jframe.logging.HttpLogger.logResponse;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;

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
                log.warn("Failed to read response body for logging: {}", HttpUriMasker.maskText(throwable.getMessage(), passwordMasker));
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
                    bodyOrPlaceholder(body, passwordMasker),
                    passwordMasker
                )
            );
        } catch (final Exception e) {
            log.warn("Failed to log response: {}", HttpUriMasker.maskText(e.getMessage(), passwordMasker));
        }
    }

    private static String bodyOrPlaceholder(final Supplier<String> body, final PasswordMasker passwordMasker) {
        try {
            return body.get();
        } catch (final Exception e) {
            log.warn("Failed to log response body: {}", HttpUriMasker.maskText(e.getMessage(), passwordMasker));
            return UNREADABLE_BODY;
        }
    }

    private static void withRequestIds(final ClientResponse response, final Runnable logging) {
        final HttpHeaders headers = response.request().getHeaders();
        HttpLogger.withRequestIds(headers.getFirst(TX_ID_HEADER), headers.getFirst(REQ_ID_HEADER), logging);
    }
}
