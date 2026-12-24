package io.github.jframe.logging.util;

import io.github.jframe.logging.masker.type.PasswordMasker;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Removes credentials from URIs for logs and spans: user info, and query values of well-known or configured fields to mask.
 */
public final class HttpUriMasker {

    private static final String MASKED_VALUE = "***";

    private static final String SCHEME_SEPARATOR = "://";

    private static final String AUTHORITY_DELIMITERS = "/?#";

    private static final char QUERY_START = '?';

    private static final char FRAGMENT_START = '#';

    private static final char PARAMETER_SEPARATOR = '&';

    private static final String TEXT_DELIMITERS = "<>\"";

    private static final String TRAILING_PUNCTUATION = "'`)]}.,;:!\\";

    private static final Set<String> CREDENTIAL_PARAMETERS = Set.of(
        "access_token",
        "refresh_token",
        "id_token",
        "token",
        "api_key",
        "apikey",
        "api-key",
        "client_secret",
        "secret",
        "password",
        "signature",
        "sig",
        "x-amz-signature",
        "x-amz-credential",
        "x-amz-security-token",
        "x-goog-signature",
        "x-goog-credential"
    );

    /** Matches on text, because {@link URI} exposes no user info for registry-based and opaque URIs. */
    private static final Pattern USER_INFO = Pattern.compile("^((?:[^/?#]*:)?//)[^/?#]*@");

    private static final Pattern MALFORMED_ESCAPE = Pattern.compile("%(?![0-9a-fA-F]{2})");

    private HttpUriMasker() {
        // Utility class, no instantiation
    }

    /**
     * Returns the loggable form of a URI.
     *
     * @param uri            the URI
     * @param passwordMasker the masker holding the configured fields to mask
     * @return the URI without user info and with sensitive query values replaced by {@code ***}
     */
    public static String mask(final URI uri, final PasswordMasker passwordMasker) {
        final String text = USER_INFO.matcher(uri.toString()).replaceFirst("$1");
        final int fragment = text.indexOf(FRAGMENT_START);
        final int end = fragment < 0 ? text.length() : fragment;
        final int query = text.indexOf(QUERY_START) + 1;
        if (query == 0 || query > end) {
            return text;
        }
        return text.substring(0, query) + maskQuery(text.substring(query, end), passwordMasker) + text.substring(end);
    }

    /**
     * Returns the loggable form of free text, such as an exception message or stack trace.
     *
     * @param text           the text, may be {@code null}
     * @param passwordMasker the masker holding the configured fields to mask
     * @return the text with every {@code scheme://} URL in it masked, or {@code null} without text
     */
    public static String maskText(final String text, final PasswordMasker passwordMasker) {
        if (text == null) {
            return null;
        }
        final StringBuilder masked = new StringBuilder(text.length());
        int position = 0;
        int separator = text.indexOf(SCHEME_SEPARATOR);
        while (separator >= 0) {
            final int start = separator + SCHEME_SEPARATOR.length();
            masked.append(text, position, start);
            position = findUrlEnd(text, start);
            appendMaskedUrl(masked, text.substring(start, position), passwordMasker);
            separator = text.indexOf(SCHEME_SEPARATOR, position);
        }
        return masked.append(text, position, text.length()).toString();
    }

    /**
     * Returns the loggable form of a raw query.
     *
     * @param rawQuery       the query as sent, still percent-encoded, may be {@code null}
     * @param passwordMasker the masker holding the configured fields to mask
     * @return the query with sensitive values replaced by {@code ***}, or {@code null} without a query
     */
    public static String maskQuery(final String rawQuery, final PasswordMasker passwordMasker) {
        if (rawQuery == null) {
            return null;
        }
        return Arrays.stream(rawQuery.split(String.valueOf(PARAMETER_SEPARATOR), -1))
            .map(parameter -> maskParameter(parameter, passwordMasker))
            .collect(Collectors.joining(String.valueOf(PARAMETER_SEPARATOR)));
    }

    private static int findUrlEnd(final String text, final int start) {
        int end = start;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end)) && TEXT_DELIMITERS.indexOf(text.charAt(end)) < 0) {
            end++;
        }
        while (end > start && TRAILING_PUNCTUATION.indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        return end;
    }

    /** Appends a URL, given without its scheme, in a single pass that also masks URLs nested in its path or query. */
    private static void appendMaskedUrl(final StringBuilder masked, final String url, final PasswordMasker passwordMasker) {
        boolean inQuery = false;
        int position = skipUserInfo(url, 0, AUTHORITY_DELIMITERS);
        while (position < url.length()) {
            final char current = url.charAt(position);
            position++;
            masked.append(current);
            if (current == QUERY_START || current == PARAMETER_SEPARATOR && inQuery) {
                inQuery = true;
                final int nameEnd = indexOfAny(url, "=&?#", position);
                if (url.startsWith("=", nameEnd) && isSensitive(decode(url.substring(position, nameEnd)), passwordMasker)) {
                    masked.append(url, position, nameEnd + 1).append(MASKED_VALUE);
                    position = indexOfAny(url, "&#", nameEnd);
                }
            } else if (current == FRAGMENT_START) {
                inQuery = false;
            } else if (url.startsWith(SCHEME_SEPARATOR, position - SCHEME_SEPARATOR.length())) {
                position = skipUserInfo(url, position, inQuery ? AUTHORITY_DELIMITERS + PARAMETER_SEPARATOR : AUTHORITY_DELIMITERS);
            }
        }
    }

    private static int skipUserInfo(final String url, final int start, final String authorityDelimiters) {
        final int end = indexOfAny(url, authorityDelimiters, start);
        return start + url.substring(start, end).lastIndexOf('@') + 1;
    }

    private static int indexOfAny(final String text, final String characters, final int start) {
        int index = start;
        while (index < text.length() && characters.indexOf(text.charAt(index)) < 0) {
            index++;
        }
        return index;
    }

    private static String maskParameter(final String parameter, final PasswordMasker passwordMasker) {
        final int separator = parameter.indexOf('=');
        if (separator < 0 || !isSensitive(decode(parameter.substring(0, separator)), passwordMasker)) {
            return parameter;
        }
        return parameter.substring(0, separator + 1) + MASKED_VALUE;
    }

    private static boolean isSensitive(final String name, final PasswordMasker passwordMasker) {
        return CREDENTIAL_PARAMETERS.contains(name.toLowerCase(Locale.ROOT)) || passwordMasker.masksField(name);
    }

    private static String decode(final String name) {
        return URLDecoder.decode(MALFORMED_ESCAPE.matcher(name).replaceAll("%25"), StandardCharsets.UTF_8);
    }
}
