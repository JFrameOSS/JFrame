package io.github.jframe.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;

import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LoggingClientHttpResponse}.
 */
@DisplayName("Logging - LoggingClientHttpResponse")
class LoggingClientHttpResponseTest extends UnitTest {

    private static final String BODY = "first-second-third";

    private final Logger httpLogger = (Logger) LoggerFactory.getLogger(HttpLogger.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger failureLogger = (Logger) LoggerFactory.getLogger(LoggingClientHttpResponse.class);
    private final ListAppender<ILoggingEvent> failureAppender = new ListAppender<>();
    private final HttpHeaders headers = new HttpHeaders();

    @Mock
    private ClientHttpResponse original;

    private PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));
    private Level previousLevel;

    /** Reads a stream up to its end. */
    @FunctionalInterface
    private interface Reader {

        void readFully(InputStream body) throws IOException;
    }

    @Override
    @BeforeEach
    public void setUp() {
        previousLevel = httpLogger.getLevel();
        httpLogger.setLevel(Level.DEBUG);
        appender.start();
        httpLogger.addAppender(appender);
        failureAppender.start();
        failureLogger.addAppender(failureAppender);
        setupEcsFields();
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
    @DisplayName("Should return the original response when DEBUG is disabled")
    void shouldReturnOriginalResponseWhenDebugIsDisabled() throws IOException {
        // Given: DEBUG disabled
        httpLogger.setLevel(Level.INFO);

        // When & Then: The response is untouched
        assertThat(HttpLogger.logResponseWhenRead(original, RESPONSE_LENGTH, passwordMasker), is(sameInstance(original)));
        verify(original, never()).getBody();
    }

    @ParameterizedTest
    @MethodSource("readers")
    @DisplayName("Should log the whole body once, however it is read")
    void shouldLogWholeBodyForEveryReadPath(final Reader reader) throws IOException {
        // Given: A response with a body
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        assertThat(appender.list, is(empty()));

        // When: Reading the body to its end and closing the response
        reader.readFully(logged.getBody());
        assertThat(theLoggedResponse(), endsWith("\t" + BODY));
        logged.close();

        // Then: It was logged once, and the original is closed
        assertThat(theLoggedResponse(), endsWith("\t" + BODY));
        verify(original).close();
    }

    private static Stream<Named<Reader>> readers() {
        return Stream.of(
            Named.of("read()", body -> {
                while (body.read() >= 0) {
                    assertThat(body.read(new byte[0]), is(0));
                }
            }),
            Named.of("read(byte[])", body -> {
                final byte[] buffer = new byte[5];
                while (body.read(buffer) >= 0) {
                    assertThat(body.available() <= BODY.length(), is(true));
                }
            }),
            Named.of("read(byte[], int, int)", body -> {
                final byte[] buffer = new byte[8];
                while (body.read(buffer, 2, 5) >= 0) {
                    assertThat(buffer[0], is((byte) 0));
                }
            }),
            Named.of("readAllBytes()", body -> assertThat(new String(body.readAllBytes(), UTF_8), is(BODY))),
            Named.of("readNBytes(int)", body -> assertThat(new String(body.readNBytes(100), UTF_8), is(BODY))),
            Named.of("transferTo()", body -> assertThat(body.transferTo(OutputStream.nullOutputStream()), is((long) BODY.length()))),
            Named.of("skip()", body -> {
                assertThat(body.skip(6), is(6L));
                assertThat(new String(body.readAllBytes(), UTF_8), is(BODY.substring(6)));
            }),
            Named.of("skipNBytes()", body -> {
                body.skipNBytes(BODY.length());
                assertThat(body.read(), is(-1));
            })
        );
    }

    @Test
    @DisplayName("Should log with the ids of the call when the body is read elsewhere")
    void shouldLogWithIdsOfCall() throws IOException {
        // Given: A response received with the ids of the call
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);

        // When: Reading its body without those ids
        EcsFields.clear();
        logged.getBody().readAllBytes();

        // Then: The ids of the call are logged, and gone afterwards
        assertThat(
            theLoggedResponse(),
            allOf(containsString(TX_ID_HEADER + ": " + TEST_TX_ID), containsString(REQ_ID_HEADER + ": " + TEST_REQUEST_ID))
        );
        assertThat(EcsFields.getValuesAsLogString(), is(""));
    }

    @Test
    @DisplayName("Should not retain a body larger than the limit")
    void shouldNotRetainBodyLargerThanLimit() throws IOException {
        // Given: A body too large for any array
        final long size = 3L * Integer.MAX_VALUE;
        final ClientHttpResponse logged = aLoggedResponse(new EndlessZeros(size), 0);

        // When: Reading it
        final byte[] buffer = new byte[1 << 20];
        long received = 0;
        for (int count = logged.getBody().read(buffer); count >= 0; count = logged.getBody().read(buffer)) {
            received += count;
        }

        // Then: The caller got all of it and its size is logged
        assertThat(received, is(size));
        assertThat(theLoggedResponse(), endsWith("\t... [TRUNCATED: " + size + " bytes]"));
    }

    @Test
    @DisplayName("Should mask a secret cut off at the maximum length")
    void shouldMaskSecretCutOffAtMaximumLength() throws IOException {
        // Given: A body whose password crosses the maximum length
        final String start = "{\"password\":\"sec";
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(start + "ret\"}"), start.length());

        // When: Reading the body
        logged.getBody().readAllBytes();

        // Then: No part of it is logged
        assertThat(theLoggedResponse(), endsWith("{\"password\":\"***... [TRUNCATED: " + (start.length() + 5) + " bytes]"));
    }

    @Test
    @DisplayName("Should log what was read when the response is closed early")
    void shouldLogPartReadWhenClosedEarly() throws IOException {
        // Given: A response of which the start was read
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        logged.getBody().readNBytes(5);

        // When: Closing it
        logged.close();

        // Then: That part is logged and the original closed
        assertThat(theLoggedResponse(), endsWith("\tfirst... [CANCELLED: 5 bytes read]"));
        verify(original).close();
    }

    @Test
    @DisplayName("Should log what was read and close the original when the body is closed early")
    void shouldLogPartReadWhenBodyIsClosedEarly() throws IOException {
        // Given: A body of which the start was read
        final InputStream body = mock(InputStream.class);
        when(body.read(any(), anyInt(), anyInt())).thenReturn(1);
        final ClientHttpResponse logged = aLoggedResponse(body, RESPONSE_LENGTH);
        logged.getBody().read(new byte[5]);

        // When: Closing the body, then the response
        logged.getBody().close();
        logged.close();

        // Then: That part is logged once and both originals are closed
        assertThat(theLoggedResponse(), endsWith("... [CANCELLED: 1 bytes read]"));
        verify(body).close();
        verify(original).close();
    }

    @Test
    @DisplayName("Should log a body read up to its content length as complete")
    void shouldLogBodyReadUpToContentLengthAsComplete() throws IOException {
        // Given: A caller that stops at the content length, like Spring's byte array converter
        headers.setContentLength(BODY.length());
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        logged.getBody().readNBytes(BODY.length());

        // When: Closing the response
        logged.close();

        // Then: The body is not reported as cancelled
        assertThat(theLoggedResponse(), endsWith("\t" + BODY));
    }

    @Test
    @DisplayName("Should log a response closed without reading its body")
    void shouldLogResponseClosedUnread() throws IOException {
        // Given: A response with a body
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);

        // When: Closing it unread
        logged.close();

        // Then: It is logged, without reading the body
        assertThat(theLoggedResponse(), allOf(containsString("Status: 200"), endsWith("\t... [CANCELLED: 0 bytes read]")));
        verify(original, never()).getBody();
        verify(original).close();
    }

    @Test
    @DisplayName("Should not report a response without content as cancelled")
    void shouldNotReportNoContentAsCancelled() throws IOException {
        // Given: A 204 response
        final ClientHttpResponse logged = aLoggedResponse(InputStream.nullInputStream(), RESPONSE_LENGTH);
        when(original.getStatusCode()).thenReturn(HttpStatus.NO_CONTENT);

        // When: Closing it unread
        logged.close();

        // Then: No body is logged
        assertThat(theLoggedResponse(), allOf(containsString("Status: 204"), not(containsString("Body:"))));
    }

    @Test
    @DisplayName("Should log an empty body")
    void shouldLogEmptyBody() throws IOException {
        // Given: A response with an empty body
        final ClientHttpResponse logged = aLoggedResponse(InputStream.nullInputStream(), RESPONSE_LENGTH);

        // When: Reading it
        assertThat(logged.getBody().read(), is(-1));
        logged.close();

        // Then: The response is logged without a body
        assertThat(theLoggedResponse(), allOf(containsString("Status: 200"), not(containsString("Body:"))));
    }

    @Test
    @DisplayName("Should give the caller the original error when reading fails")
    void shouldGiveCallerOriginalErrorWhenReadingFails() throws IOException {
        // Given: A body that breaks off
        final IOException failure = new IOException("connection reset");
        final InputStream body = mock(InputStream.class);
        when(body.read(any(), anyInt(), anyInt())).thenThrow(failure);
        final ClientHttpResponse logged = aLoggedResponse(body, RESPONSE_LENGTH);

        // When: Reading it
        final IOException thrown = assertThrows(IOException.class, () -> logged.getBody().readAllBytes());
        logged.close();

        // Then: The caller sees the original error, and the failure is logged once
        assertThat(thrown, is(sameInstance(failure)));
        assertThat(theLoggedResponse(), endsWith("[ERROR_READING_BODY]"));
        verify(original).close();
    }

    @Test
    @DisplayName("Should continue the same body when it is requested again")
    void shouldContinueBodyWhenRequestedAgain() throws IOException {
        // Given: A body that was read in part
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        logged.getBody().readNBytes(6);

        // When: Requesting it again
        final String rest = new String(logged.getBody().readAllBytes(), UTF_8);

        // Then: Reading continues, and the whole body is logged
        assertThat(rest, is(BODY.substring(6)));
        assertThat(theLoggedResponse(), endsWith("\t" + BODY));
    }

    @Test
    @DisplayName("Should keep a body repeatable when the original is")
    void shouldKeepBodyRepeatableWhenOriginalIs() throws IOException {
        // Given: An original that gives a new stream each time, like a buffering request factory
        final ClientHttpResponse logged = aLoggedResponse(InputStream.nullInputStream(), RESPONSE_LENGTH);
        when(original.getBody()).thenAnswer(invocation -> new ByteArrayInputStream(BODY.getBytes(UTF_8)));

        // When: Reading the body twice
        final String first = new String(logged.getBody().readAllBytes(), UTF_8);
        final String second = new String(logged.getBody().readAllBytes(), UTF_8);

        // Then: Both reads are complete and it is logged once
        assertThat(List.of(first, second), is(List.of(BODY, BODY)));
        assertThat(theLoggedResponse(), endsWith("\t" + BODY));
    }

    @Test
    @DisplayName("Should not break the call when logging fails")
    void shouldNotBreakCallWhenLoggingFails() throws IOException {
        // Given: Masking and status that fail
        passwordMasker = mock(PasswordMasker.class);
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(new IllegalStateException("boom"));
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        when(original.getStatusCode()).thenThrow(new IOException("boom"));

        // When: Reading and closing
        final String body = new String(logged.getBody().readAllBytes(), UTF_8);
        logged.close();

        // Then: The caller does not notice
        assertThat(body, is(BODY));
        verify(original).close();
    }

    @Test
    @DisplayName("Should log a placeholder when the body cannot be masked")
    void shouldLogPlaceholderWhenMaskingFails() throws IOException {
        // Given: Masking that fails
        passwordMasker = mock(PasswordMasker.class);
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(new IllegalStateException("boom"));
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);

        // When: Reading the body
        logged.getBody().readAllBytes();

        // Then: The response is logged without the body
        assertThat(theLoggedResponse(), endsWith("[ERROR_READING_BODY]"));
    }

    @Test
    @DisplayName("Should close the original when logging fails on an early close")
    void shouldCloseOriginalWhenLoggingFailsOnEarlyClose() throws IOException {
        // Given: A response whose status cannot be read
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        when(original.getStatusCode()).thenThrow(new IOException("boom"));

        // When: Closing it unread
        logged.close();

        // Then: The original is closed
        verify(original).close();
    }

    @Test
    @DisplayName("Should mask URL secrets in the message of a failed body read")
    void shouldMaskUrlSecretsWhenReadingFails() throws IOException {
        // Given: A body that fails with a secret in the message
        final IOException failure = new IOException("GET http://h?token=abc123 failed");
        final InputStream body = mock(InputStream.class);
        when(body.read(any(), anyInt(), anyInt())).thenThrow(failure);
        final ClientHttpResponse logged = aLoggedResponse(body, RESPONSE_LENGTH);

        // When: Reading it
        final IOException thrown = assertThrows(IOException.class, () -> logged.getBody().readAllBytes());

        // Then: The caller gets the original error and the log a masked message
        assertThat(thrown, is(sameInstance(failure)));
        assertThat(theLoggedFailures(), contains("Failed to read response body for logging: GET http://h?token=*** failed"));
    }

    @Test
    @DisplayName("Should mask URL secrets in the message of a logging failure")
    void shouldMaskUrlSecretsWhenLoggingFails() throws IOException {
        // Given: Masking and status that fail with a secret in the message
        passwordMasker = mock(PasswordMasker.class);
        when(passwordMasker.maskPasswordsIn(anyString())).thenThrow(new IllegalStateException("GET http://h?token=abc123 failed"));
        final ClientHttpResponse logged = aLoggedResponse(anInputStreamWith(BODY), RESPONSE_LENGTH);
        when(original.getStatusCode()).thenThrow(new IOException("GET http://h?token=abc123 failed"));

        // When: Reading the body
        logged.getBody().readAllBytes();

        // Then: Both failures are logged masked
        assertThat(
            theLoggedFailures(),
            contains(
                "Failed to log response body: GET http://h?token=*** failed",
                "Failed to log response: GET http://h?token=*** failed"
            )
        );
    }

    private ClientHttpResponse aLoggedResponse(final InputStream body, final int responseLength) throws IOException {
        when(original.getStatusCode()).thenReturn(HttpStatus.OK);
        when(original.getHeaders()).thenReturn(headers);
        when(original.getBody()).thenReturn(body);
        return HttpLogger.logResponseWhenRead(original, responseLength, passwordMasker);
    }

    private List<String> theLoggedFailures() {
        return failureAppender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private String theLoggedResponse() {
        assertThat(appender.list, hasSize(1));
        return appender.list.getFirst().getFormattedMessage();
    }

    /** Gives a number of zero bytes without storing them. */
    private static final class EndlessZeros extends InputStream {

        private long remaining;

        private EndlessZeros(final long size) {
            this.remaining = size;
        }

        @Override
        public int read() {
            return remaining-- > 0 ? 0 : -1;
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) {
            if (remaining == 0) {
                return -1;
            }
            final int count = (int) Math.min(length, remaining);
            remaining -= count;
            return count;
        }
    }
}
