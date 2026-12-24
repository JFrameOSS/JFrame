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

    private static final String PARAMETER_SEPARATOR = "&";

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
        final int fragment = text.indexOf('#');
        final int end = fragment < 0 ? text.length() : fragment;
        final int query = text.indexOf('?') + 1;
        if (query == 0 || query > end) {
            return text;
        }
        return text.substring(0, query) + maskQuery(text.substring(query, end), passwordMasker) + text.substring(end);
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
        return Arrays.stream(rawQuery.split(PARAMETER_SEPARATOR, -1))
            .map(parameter -> maskParameter(parameter, passwordMasker))
            .collect(Collectors.joining(PARAMETER_SEPARATOR));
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
