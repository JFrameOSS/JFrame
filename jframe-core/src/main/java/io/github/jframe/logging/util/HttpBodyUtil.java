package io.github.jframe.logging.util;

import io.github.jframe.logging.masker.type.PasswordMasker;

/** Truncates and masks HTTP bodies for logging. */
public final class HttpBodyUtil {

    private HttpBodyUtil() {
        // Utility class, no instantiation
    }

    /**
     * Truncates content, appending its original length and hash.
     *
     * @param bodyContent the content, may be {@code null}
     * @param maxLength   the maximum length, or -1 for unlimited
     * @return the content, truncated when too long
     */
    public static String compressBody(final String bodyContent, final int maxLength) {
        if (bodyContent == null || maxLength == -1 || bodyContent.length() <= maxLength) {
            return bodyContent;
        }

        final String truncated = bodyContent.substring(0, maxLength);
        final String hash = Integer.toHexString(bodyContent.hashCode());
        return truncated + "... [TRUNCATED: " + bodyContent.length() + " chars, hash=" + hash + "]";
    }

    /**
     * Truncates as {@link #compressBody}, then masks.
     *
     * @param bodyContent    the content, may be {@code null}
     * @param maxLength      the maximum length, or -1 for unlimited
     * @param passwordMasker the masker, may be {@code null}
     * @return the loggable content
     */
    public static String compressAndMaskBody(final String bodyContent, final int maxLength, final PasswordMasker passwordMasker) {
        if (bodyContent == null) {
            return null;
        }

        final String compressed = compressBody(bodyContent, maxLength);
        return passwordMasker != null ? passwordMasker.maskPasswordsIn(compressed) : compressed;
    }
}
