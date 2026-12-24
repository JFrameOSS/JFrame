package io.github.jframe.logging;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpBodyUtil;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.web.reactive.function.client.ClientResponse;

import static io.github.jframe.logging.HttpLogger.logResponse;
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
     * Logs the status code, headers and body of a reactive client response.
     *
     * @param response       the ClientResponse to log
     * @param responseLength the maximum response length to log
     * @param passwordMasker the password masker to use for masking sensitive fields
     * @return a Mono that emits the logged ClientResponse
     */
    public static Mono<ClientResponse> logReactiveResponse(final ClientResponse response, final int responseLength,
        final PasswordMasker passwordMasker) {
        return response.bodyToMono(DataBuffer.class)
            .switchIfEmpty(Mono.defer(() -> {
                final DataBufferFactory bufferFactory = new DefaultDataBufferFactory();
                return Mono.just(bufferFactory.wrap(new byte[0]));
            }))
            .map(dataBuffer -> {
                try {
                    final String bodyContent = dataBuffer.toString(UTF_8);
                    logResponse(
                        response.statusCode(),
                        response.headers().asHttpHeaders(),
                        HttpBodyUtil.compressAndMaskBody(bodyContent, responseLength, passwordMasker),
                        passwordMasker
                    );
                } catch (final Exception e) {
                    log.warn("Failed to log response body: {}", e.getMessage());
                    logResponse(response.statusCode(), response.headers().asHttpHeaders(), "[ERROR_READING_BODY]", passwordMasker);
                }
                return ClientResponse.create(response.statusCode(), response.strategies())
                    .headers(headers -> headers.addAll(response.headers().asHttpHeaders()))
                    .body(Flux.just(dataBuffer))
                    .request(response.request())
                    .build();
            })
            .onErrorResume(throwable -> {
                log.warn("Failed to read response body for logging: {}", throwable.getMessage());
                logResponse(response.statusCode(), response.headers().asHttpHeaders(), "[ERROR_READING_BODY]", passwordMasker);
                return Mono.just(response);
            });
    }
}
