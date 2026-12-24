package io.github.jframe.logging.wrapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.util.Arrays;

import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Simple type of {@link ClientHttpResponse} that reads the response's body into memory, thus allowing for multiple invocations of
 * {@link #getBody()}.
 */
public final class BufferedClientHttpResponse implements ClientHttpResponse {

    private static final int UNLIMITED = -1;

    private final ClientHttpResponse delegate;

    /** Full buffered body — always complete. */
    private byte[] body;

    /**
     * Constructs a BufferedClientHttpResponse.
     *
     * @param response the ClientHttpResponse to buffer
     */
    public BufferedClientHttpResponse(final ClientHttpResponse response) {
        this.delegate = response;
    }

    @NonNull
    @Override
    public HttpStatusCode getStatusCode() throws IOException {
        return this.delegate.getStatusCode();
    }

    @NonNull
    @Override
    public String getStatusText() throws IOException {
        return this.delegate.getStatusText();
    }

    @NonNull
    @Override
    public HttpHeaders getHeaders() {
        return this.delegate.getHeaders();
    }

    @NonNull
    @Override
    public InputStream getBody() throws IOException {
        if (this.body == null) {
            this.body = StreamUtils.copyToByteArray(this.delegate.getBody());
        }
        return new ByteArrayInputStream(this.body);
    }

    @Override
    public void close() {
        this.delegate.close();
    }

    /**
     * Returns the body of the response as a UTF-8 string.
     *
     * @return the body
     * @throws IOException if an I/O error occurs while reading the body
     */
    public String getBodyAsString() throws IOException {
        return getCappedBodyAsString(UNLIMITED);
    }

    /**
     * Returns at most {@code maxBytes} bytes of the body as UTF-8; {@code -1} is unlimited.
     */
    String getCappedBodyAsString(final int maxBytes) throws IOException {
        return decodeWithCap(getBody().readAllBytes(), maxBytes);
    }

    private static String decodeWithCap(final byte[] fullBytes, final int maxBytes) throws IOException {
        if (fullBytes == null || fullBytes.length == 0 || maxBytes == 0) {
            return "";
        }
        final byte[] slice = (maxBytes == UNLIMITED || maxBytes >= fullBytes.length)
            ? fullBytes
            : Arrays.copyOf(fullBytes, maxBytes);
        return UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
            .decode(ByteBuffer.wrap(slice))
            .toString();
    }
}
