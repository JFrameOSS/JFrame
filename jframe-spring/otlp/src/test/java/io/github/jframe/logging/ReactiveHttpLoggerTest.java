package io.github.jframe.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ReactiveHttpLogger}.
 */
@DisplayName("Logging - ReactiveHttpLogger")
class ReactiveHttpLoggerTest extends UnitTest {

    private final Logger httpLogger = (Logger) LoggerFactory.getLogger(HttpLogger.class);

    @Mock
    private PasswordMasker passwordMasker;

    private Level previousLevel;

    @Override
    @BeforeEach
    public void setUp() {
        previousLevel = httpLogger.getLevel();
        httpLogger.setLevel(Level.DEBUG);
    }

    @Override
    @AfterEach
    public void tearDown() {
        httpLogger.setLevel(previousLevel);
        super.tearDown();
    }

    @Test
    @DisplayName("Should keep reactive response body intact when logging fails")
    void shouldKeepResponseBodyWhenLoggingFails() {
        // Given: A single-subscription response body (like Netty) and a masker that fails
        final Sinks.Many<DataBuffer> body = Sinks.many().unicast().onBackpressureBuffer();
        body.tryEmitNext(DefaultDataBufferFactory.sharedInstance.wrap("payload".getBytes(UTF_8)));
        body.tryEmitComplete();
        final ClientResponse response = ClientResponse.create(HttpStatus.OK).body(body.asFlux()).build();
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(new IllegalStateException("boom"));

        // When: Logging the reactive response
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block();

        // Then: The downstream consumer still receives the body
        assertThat(logged.bodyToMono(String.class).block(), is("payload"));
    }

    @Test
    @DisplayName("Should pass the response through unread when DEBUG is disabled")
    void shouldPassResponseThroughWhenDebugIsDisabled() {
        // Given: DEBUG disabled and a body that records whether it is read
        httpLogger.setLevel(Level.INFO);
        final AtomicBoolean read = new AtomicBoolean();
        final Flux<DataBuffer> body = Flux.<DataBuffer>empty().doOnSubscribe(subscription -> read.set(true));
        final ClientResponse response = ClientResponse.create(HttpStatus.OK).body(body).build();

        // When: Logging the reactive response
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block();

        // Then: The caller gets the original response with its body still unread
        assertThat(logged, is(sameInstance(response)));
        assertThat(read.get(), is(false));
    }

    @Test
    @DisplayName("Should give the caller the original error when reading the body fails")
    void shouldGiveCallerOriginalErrorWhenReadingBodyFails() {
        // Given: A single-subscription response body (like Netty) that breaks off halfway
        final IOException failure = new IOException("connection reset");
        final Sinks.Many<DataBuffer> body = Sinks.many().unicast().onBackpressureBuffer();
        body.tryEmitNext(DefaultDataBufferFactory.sharedInstance.wrap("pay".getBytes(UTF_8)));
        body.tryEmitError(failure);
        final ClientResponse response = ClientResponse.create(HttpStatus.BAD_GATEWAY).body(body.asFlux()).build();

        // When: Logging the reactive response and reading its body
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block();
        final Throwable received = logged.bodyToMono(String.class)
            .map(content -> new Throwable("body was read: " + content))
            .onErrorResume(Mono::just)
            .block();

        // Then: The caller sees the status and the original error
        assertThat(logged.statusCode(), is(HttpStatus.BAD_GATEWAY));
        assertThat(received, is(sameInstance(failure)));
    }

    @Test
    @DisplayName("Should keep response cookies when logging")
    void shouldKeepResponseCookiesWhenLogging() {
        // Given: A response that sets a cookie
        final ClientResponse response = ClientResponse.create(HttpStatus.OK).cookie("SESSION", "abc").body("payload").build();

        // When: Logging the reactive response
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block();

        // Then: The caller still receives the cookie
        assertThat(logged.cookies().getFirst("SESSION").getValue(), is("abc"));
    }
}
