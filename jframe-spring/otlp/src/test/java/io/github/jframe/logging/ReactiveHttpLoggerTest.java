package io.github.jframe.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.reactivestreams.Subscription;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DataBufferWrapper;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.core.io.buffer.PooledDataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeStrategies;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ReactiveHttpLogger}.
 */
@DisplayName("Logging - ReactiveHttpLogger")
class ReactiveHttpLoggerTest extends UnitTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final Logger httpLogger = (Logger) LoggerFactory.getLogger(HttpLogger.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger failureLogger = (Logger) LoggerFactory.getLogger(ReactiveHttpLogger.class);
    private final ListAppender<ILoggingEvent> failureAppender = new ListAppender<>();
    private final List<CountingDataBuffer> buffers = new ArrayList<>();

    @Mock
    private PasswordMasker passwordMasker;

    private Level previousLevel;

    @Override
    @BeforeEach
    public void setUp() {
        previousLevel = httpLogger.getLevel();
        httpLogger.setLevel(Level.DEBUG);
        appender.start();
        httpLogger.addAppender(appender);
        failureAppender.start();
        failureLogger.addAppender(failureAppender);
    }

    @Override
    @AfterEach
    public void tearDown() {
        httpLogger.detachAppender(appender);
        failureLogger.detachAppender(failureAppender);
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

    @Test
    @DisplayName("Should release every buffer once when the caller reads the body")
    void shouldReleaseEveryBufferOnceWhenBodyIsRead() {
        // Given: A response body in several chunks
        final ClientResponse logged = logResponseWith(aBodyOf("first-", "second-", "third"), RESPONSE_LENGTH);

        // When: Reading the body
        final String body = logged.bodyToMono(String.class).block();

        // Then: The body is complete, logged and released
        assertThat(body, is("first-second-third"));
        assertThat(theLoggedResponse(), endsWith("first-second-third"));
        assertBuffersReleasedOnce(3);
    }

    @Test
    @DisplayName("Should release every buffer once when reading the body fails")
    void shouldReleaseEveryBufferOnceWhenReadingFails() {
        // Given: A response body that breaks off after a chunk
        final IOException failure = new IOException("connection reset");
        final ClientResponse logged = logResponseWith(aBodyOf("first").concatWith(Flux.error(failure)), RESPONSE_LENGTH);

        // When: Reading the body
        final Throwable received = logged.bodyToMono(String.class).map(Throwable::new).onErrorResume(Mono::just).block();

        // Then: The caller sees the original error, the failure is logged and the chunk released
        assertThat(received, is(sameInstance(failure)));
        assertThat(theLoggedResponse(), endsWith("[ERROR_READING_BODY]"));
        assertBuffersReleasedOnce(1);
    }

    @Test
    @DisplayName("Should release every buffer once and log what was read when the caller cancels")
    void shouldReleaseEveryBufferOnceWhenCallerCancels() {
        // Given: A response body that does not end
        final ClientResponse logged = logResponseWith(aBodyOf("first").concatWith(Flux.never()), RESPONSE_LENGTH);

        // When: Reading only the first chunk
        logged.bodyToFlux(DataBuffer.class).doOnNext(DataBufferUtils::release).blockFirst();

        // Then: The part read is logged as such and released
        assertThat(theLoggedResponse(), endsWith("first... [CANCELLED: 5 bytes read]"));
        assertBuffersReleasedOnce(1);
    }

    @Test
    @DisplayName("Should log the body and release every buffer once when the caller discards it")
    void shouldReleaseEveryBufferOnceWhenCallerDiscardsBody() {
        // Given: A response body in several chunks
        final ClientResponse logged = logResponseWith(aBodyOf("first-", "second"), RESPONSE_LENGTH);

        // When: Releasing the body unread
        logged.releaseBody().block();

        // Then: The body is logged and released
        assertThat(theLoggedResponse(), endsWith("first-second"));
        assertBuffersReleasedOnce(2);
    }

    @Test
    @DisplayName("Should not read any buffer when the caller never subscribes to the body")
    void shouldNotReadBufferWhenCallerNeverSubscribes() {
        // When: Logging a response without reading its body
        logResponseWith(aBodyOf("first"), RESPONSE_LENGTH);

        // Then: No buffer was requested, so none can leak
        assertThat(buffers, is(empty()));
    }

    @Test
    @DisplayName("Should release every buffer once when body and header masking fail")
    void shouldReleaseEveryBufferOnceWhenLoggingFails() {
        // Given: A masker that fails for the body and the headers
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(new IllegalStateException("boom"));
        when(passwordMasker.masksField(anyString())).thenThrow(new IllegalStateException("boom"));
        final ClientResponse response = ClientResponse.create(HttpStatus.OK)
            .header("X-Custom", "value")
            .body(aBodyOf("first-", "second"))
            .build();
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block();

        // When: Reading the body
        final String body = logged.bodyToMono(String.class).block();

        // Then: The caller does not notice
        assertThat(body, is("first-second"));
        assertBuffersReleasedOnce(2);
    }

    @Test
    @DisplayName("Should apply the codec limit of the caller")
    void shouldApplyCodecLimitOfCaller() {
        // Given: A caller that accepts ten bytes in memory
        final ExchangeStrategies strategies = ExchangeStrategies.builder()
            .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(10))
            .build();
        final ClientResponse response = ClientResponse.create(HttpStatus.OK, strategies).body(aBodyOf("first-", "second")).build();
        final ClientResponse logged = ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, aRealMasker()).block();

        // When & Then: Reading the body in memory is refused
        assertThrows(DataBufferLimitException.class, () -> logged.bodyToMono(String.class).block());
        assertBuffersReleasedOnce(2);
    }

    @Test
    @DisplayName("Should log an empty body")
    void shouldLogEmptyBody() {
        // Given: A response without a body
        final ClientResponse logged = logResponseWith(Flux.empty(), RESPONSE_LENGTH);

        // When: Reading the body
        final String body = logged.bodyToMono(String.class).block();

        // Then: The caller gets nothing and the response is logged
        assertThat(body, is(nullValue()));
        assertThat(theLoggedResponse(), containsString("Status: 200"));
    }

    @Test
    @DisplayName("Should log once when the body is subscribed to again")
    void shouldLogOnceWhenBodyIsSubscribedToAgain() {
        // Given: A response whose body has been read
        final ClientResponse logged = logResponseWith(aBodyOf("payload"), RESPONSE_LENGTH);
        logged.bodyToMono(String.class).block();

        // When: Releasing the body afterwards, like WebClient.exchangeToMono does
        logged.releaseBody().block();

        // Then: The response is logged once
        assertThat(appender.list, hasSize(1));
        assertBuffersReleasedOnce(2);
    }

    @Test
    @DisplayName("Should log once when a cancel signal arrives after completion")
    void shouldLogOnceWhenCancelledAfterCompletion() {
        // Given: A response body that has been read completely
        final AtomicReference<Subscription> subscription = new AtomicReference<>();
        final ClientResponse logged = logResponseWith(aBodyOf("payload"), RESPONSE_LENGTH);
        logged.bodyToFlux(DataBuffer.class).doOnSubscribe(subscription::set).doOnNext(DataBufferUtils::release).blockLast();

        // When: Cancelling afterwards
        subscription.get().cancel();

        // Then: Only the complete body is logged
        assertThat(theLoggedResponse(), endsWith("\tpayload"));
    }

    @Test
    @DisplayName("Should not log a secret cut off at the maximum length")
    void shouldNotLogSecretCutOffAtMaximumLength() {
        // Given: A body whose password value crosses the maximum length
        final String start = "{\"user\":\"jane\",\"password\":\"sec";
        final String rest = "ret123\",\"filler\":\"0123456789\"}";
        final ClientResponse logged = logResponseWith(aBodyOf(start, rest), start.length());

        // When: Reading the body
        logged.releaseBody().block();

        // Then: The part of the secret before the limit is masked and the truncation still visible
        assertThat(
            theLoggedResponse(),
            allOf(
                endsWith("\"password\":\"***... [TRUNCATED: " + (start + rest).length() + " bytes]"),
                not(containsString("sec"))
            )
        );
    }

    @Test
    @DisplayName("Should decode a character split over chunks")
    void shouldDecodeCharacterSplitOverChunks() {
        // Given: A body with the bytes of one character in different chunks
        final byte[] bytes = "a\u20acb".getBytes(UTF_8);
        final Flux<DataBuffer> body = Flux.range(0, bytes.length).map(
            index -> aCountedBuffer(
                new byte[] {
                    bytes[index]
                }
            )
        );
        final ClientResponse logged = logResponseWith(body, RESPONSE_LENGTH);

        // When: Reading the body
        logged.releaseBody().block();

        // Then: The character is logged intact
        assertThat(theLoggedResponse(), endsWith("\ta\u20acb"));
    }

    @ParameterizedTest(name = "length={1}")
    @CsvSource(
        {
            "\u20ac\u20ac\u20ac\u20ac\u20ac\u20ac, 3, \u20ac\u20ac\u20ac, 18",
            "ab\uD83D\uDE00cdefghijklmnop, 3, ab, 20",
            "ab\uD83D\uDE00cdefghijklmnop, 4, ab\uD83D\uDE00, 20"
        }
    )
    @DisplayName("Should not log half a character at the maximum length")
    void shouldNotLogHalfCharacterAtMaximumLength(final String content, final int length, final String expected, final int size) {
        // Given: A body with a multi-byte character at the maximum length
        final ClientResponse logged = logResponseWith(aBodyOf(content), length);

        // When: Reading the body
        logged.releaseBody().block();

        // Then: Only whole characters are logged
        assertThat(theLoggedResponse(), endsWith("\t" + expected + "... [TRUNCATED: " + size + " bytes]"));
    }

    @Test
    @DisplayName("Should log the whole body when the length is unlimited")
    void shouldLogWholeBodyWhenLengthIsUnlimited() {
        // Given: A body and no maximum length
        final ClientResponse logged = logResponseWith(aBodyOf("first-", "second"), -1);

        // When: Reading the body
        logged.releaseBody().block();

        // Then: The body is logged completely
        assertThat(theLoggedResponse(), endsWith("\tfirst-second"));
    }

    @Test
    @DisplayName("Should mask URL secrets in the message of a failed body read")
    void shouldMaskUrlSecretsWhenReadingFails() {
        // Given: A body that fails with a secret in the message
        final IOException failure = new IOException("GET http://h?token=abc123 failed");
        final ClientResponse logged = logResponseWith(Flux.error(failure), RESPONSE_LENGTH);

        // When: Reading the body
        final Throwable received = logged.bodyToMono(String.class).map(Throwable::new).onErrorResume(Mono::just).block(TIMEOUT);

        // Then: The caller gets the original error and the log a masked message
        assertThat(received, is(sameInstance(failure)));
        assertThat(theLoggedFailures(), contains("Failed to read response body for logging: GET http://h?token=*** failed"));
    }

    @Test
    @DisplayName("Should mask URL secrets in the message of a logging failure")
    void shouldMaskUrlSecretsWhenLoggingFails() {
        // Given: A masker that fails for the body and the headers with a secret in the message
        final IllegalStateException failure = new IllegalStateException("GET http://h?token=abc123 failed");
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(failure);
        when(passwordMasker.masksField(anyString())).thenThrow(failure);
        final ClientResponse response = ClientResponse.create(HttpStatus.OK).header("X-Custom", "value").body(aBodyOf("payload")).build();

        // When: Reading the body
        ReactiveHttpLogger.logReactiveResponse(response, RESPONSE_LENGTH, passwordMasker).block(TIMEOUT).releaseBody().block(TIMEOUT);

        // Then: Both failures are logged masked
        assertThat(
            theLoggedFailures(),
            contains(
                "Failed to log response body: GET http://h?token=*** failed",
                "Failed to log response: GET http://h?token=*** failed"
            )
        );
    }

    private ClientResponse logResponseWith(final Flux<DataBuffer> body, final int responseLength) {
        final ClientResponse response = ClientResponse.create(HttpStatus.OK).body(body).build();
        return ReactiveHttpLogger.logReactiveResponse(response, responseLength, aRealMasker()).block(TIMEOUT);
    }

    private List<String> theLoggedFailures() {
        return failureAppender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private String theLoggedResponse() {
        assertThat(appender.list, hasSize(1));
        return appender.list.getFirst().getFormattedMessage();
    }

    private void assertBuffersReleasedOnce(final int expectedBuffers) {
        assertThat(buffers, hasSize(expectedBuffers));
        assertThat(buffers.stream().map(buffer -> buffer.releases.get()).toList(), everyItem(is(1)));
    }

    private Flux<DataBuffer> aBodyOf(final String... chunks) {
        return Flux.fromArray(chunks).map(chunk -> aCountedBuffer(chunk.getBytes(UTF_8)));
    }

    private DataBuffer aCountedBuffer(final byte[] content) {
        final CountingDataBuffer buffer = new CountingDataBuffer(DefaultDataBufferFactory.sharedInstance.wrap(content));
        buffers.add(buffer);
        return buffer;
    }

    private static PasswordMasker aRealMasker() {
        return new PasswordMasker(List.of("password"));
    }

    /** Counts releases, also those of a buffer already released. */
    private static final class CountingDataBuffer extends DataBufferWrapper implements PooledDataBuffer {

        private final AtomicInteger releases = new AtomicInteger();

        private CountingDataBuffer(final DataBuffer delegate) {
            super(delegate);
        }

        @Override
        public boolean isAllocated() {
            return true;
        }

        @Override
        public PooledDataBuffer retain() {
            releases.decrementAndGet();
            return this;
        }

        @Override
        public PooledDataBuffer touch(final Object hint) {
            return this;
        }

        @Override
        public boolean release() {
            releases.incrementAndGet();
            return true;
        }
    }
}
