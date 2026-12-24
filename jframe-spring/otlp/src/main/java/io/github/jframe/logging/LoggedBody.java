package io.github.jframe.logging;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.springframework.core.io.buffer.DataBuffer;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Keeps the start of a body for logging. Safe to describe from another thread, where a cancel signal can come from.
 */
final class LoggedBody {

    static final String UNREADABLE = "[ERROR_READING_BODY]";

    private static final int MAX_BYTES_PER_CHAR = 3;

    private final ByteArrayOutputStream start = new ByteArrayOutputStream();
    private final int maxLength;
    private final long maxBytes;
    private final AtomicLong size = new AtomicLong();

    /** Keeps one character more than is logged, so an incomplete one at the end is always cut off. */
    LoggedBody(final int maxLength) {
        this.maxLength = maxLength < 0 ? Integer.MAX_VALUE : maxLength;
        this.maxBytes = (this.maxLength + 1L) * MAX_BYTES_PER_CHAR;
    }

    /** Adds the readable bytes of a buffer, without changing its position. */
    void append(final DataBuffer buffer) {
        final byte[] bytes = new byte[remainingFor(buffer.readableByteCount())];
        buffer.toByteBuffer(buffer.readPosition(), ByteBuffer.wrap(bytes), 0, bytes.length);
        start.write(bytes, 0, bytes.length);
        size.addAndGet(buffer.readableByteCount());
    }

    /** Adds a part of an array. */
    void append(final byte[] bytes, final int offset, final int length) {
        start.write(bytes, offset, remainingFor(length));
        size.addAndGet(length);
    }

    /** Returns the number of bytes read so far, including those not kept. */
    long bytesRead() {
        return size.get();
    }

    private int remainingFor(final int length) {
        return (int) Math.min(length, maxBytes - start.size());
    }

    /** Returns the text, or {@link #UNREADABLE} when it cannot be made; the failure goes to the caller's log. */
    static String textOrPlaceholder(final Callable<String> text, final PasswordMasker passwordMasker, final Logger log) {
        try {
            return text.call();
        } catch (final Exception e) {
            log.warn("Failed to log response body: {}", HttpUriMasker.maskText(e.getMessage(), passwordMasker));
            return UNREADABLE;
        }
    }

    /** Returns the masked text of a body that was read to its end. */
    String describe(final PasswordMasker passwordMasker) {
        final String text = start.toString(UTF_8);
        return text.length() > maxLength
            ? maskStart(text, passwordMasker) + "... [TRUNCATED: " + size + " bytes]"
            : passwordMasker.maskPasswordsIn(text);
    }

    /** Returns the masked text of a body that was not read to its end. */
    String describeCancelled(final PasswordMasker passwordMasker) {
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
