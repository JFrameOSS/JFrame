package io.github.jframe.logging;

import io.github.jframe.logging.ecs.EcsField;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpBodyUtil;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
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

    private ReactiveHttpLogger() {
        // Utility class, no instantiation
    }

    /**
     * Logs the status code, headers and body of a reactive client response, or returns it unread when logging is disabled.
     *
     * @param response       the ClientResponse to log
     * @param responseLength the maximum response length to log
     * @param passwordMasker the password masker to use for masking sensitive fields
     * @return a Mono that emits the logged ClientResponse
     */
    public static Mono<ClientResponse> logReactiveResponse(final ClientResponse response, final int responseLength,
        final PasswordMasker passwordMasker) {
        if (!HttpLogger.isEnabled()) {
            return Mono.just(response);
        }
        return response.bodyToMono(DataBuffer.class)
            .switchIfEmpty(Mono.defer(() -> {
                final DataBufferFactory bufferFactory = new DefaultDataBufferFactory();
                return Mono.just(bufferFactory.wrap(new byte[0]));
            }))
            .map(dataBuffer -> {
                withRequestIds(response, () -> logBody(response, dataBuffer, responseLength, passwordMasker));
                return withBody(response, Flux.just(dataBuffer));
            })
            .onErrorResume(throwable -> {
                withRequestIds(response, () -> {
                    log.warn("Failed to read response body for logging: {}", throwable.getMessage());
                    logUnreadableBody(response, passwordMasker);
                });
                return Mono.just(withBody(response, Flux.error(throwable)));
            });
    }

    private static void logBody(final ClientResponse response, final DataBuffer dataBuffer, final int responseLength,
        final PasswordMasker passwordMasker) {
        try {
            logResponse(
                response.statusCode(),
                response.headers().asHttpHeaders(),
                HttpBodyUtil.compressAndMaskBody(dataBuffer.toString(UTF_8), responseLength, passwordMasker),
                passwordMasker
            );
        } catch (final Exception e) {
            log.warn("Failed to log response body: {}", e.getMessage());
            logUnreadableBody(response, passwordMasker);
        }
    }

    private static void logUnreadableBody(final ClientResponse response, final PasswordMasker passwordMasker) {
        logResponse(response.statusCode(), response.headers().asHttpHeaders(), "[ERROR_READING_BODY]", passwordMasker);
    }

    private static ClientResponse withBody(final ClientResponse response, final Flux<DataBuffer> body) {
        return response.mutate().body(consumed -> body).request(response.request()).build();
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
}
