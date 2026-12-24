package io.github.jframe.logging.wrapper;

import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Matches header values following the JAX-RS 4.0 {@code containsHeaderString} contract. */
final class HeaderValueMatcher {

    private HeaderValueMatcher() {
        // Utility class
    }

    /**
     * Tests the trimmed parts of a header value.
     *
     * @param headerValue    the header value, or {@code null} if the header is absent
     * @param separatorRegex the separator, or {@code null} to test the value as a whole
     * @param valuePredicate the test for each part
     * @return {@code true} if any part matches
     */
    static boolean anyMatch(final String headerValue, final String separatorRegex, final Predicate<String> valuePredicate) {
        if (headerValue == null) {
            return false;
        }
        final Stream<String> parts = separatorRegex == null
            ? Stream.of(headerValue)
            : Pattern.compile(separatorRegex).splitAsStream(headerValue);
        return parts.map(String::trim).anyMatch(valuePredicate);
    }
}
