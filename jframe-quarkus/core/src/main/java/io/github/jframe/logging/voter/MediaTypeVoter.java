package io.github.jframe.logging.voter;

import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Media type voter allows configuration of allowed media types for JAX-RS filter decisions. */
@Slf4j
public class MediaTypeVoter {

    private static final String WILDCARD = "*";

    private static final String WILDCARD_ALL = "*/*";

    /** The configured allowed content types, pre-normalised (trimmed + lowercased) at construction. */
    private final List<String> normalizedAllowedTypes;

    /** The fallback value when content type is absent or allowed list is empty. */
    private final boolean matchIfEmpty;

    /**
     * Constructs a new {@code MediaTypeVoter}.
     *
     * @param allowedContentTypes the list of allowed content type strings (e.g. "application/json")
     * @param matchIfEmpty        the value returned when content type or allowed list is absent
     */
    public MediaTypeVoter(final List<String> allowedContentTypes, final boolean matchIfEmpty) {
        this.normalizedAllowedTypes = allowedContentTypes == null
            ? List.of()
            : allowedContentTypes.stream()
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableList());
        this.matchIfEmpty = matchIfEmpty;
        log.debug("Configured allowed content types: '{}'.", allowedContentTypes);
    }

    /**
     * Returns {@code true} if the given content type matches one of the allowed types.
     *
     * @param contentType the raw Content-Type header value (may be null or blank)
     * @return match result; falls back to {@code matchIfEmpty} when input or list is absent
     */
    public boolean matches(final String contentType) {
        if (contentType == null || contentType.isBlank() || normalizedAllowedTypes.isEmpty()) {
            return matchIfEmpty;
        }
        return evaluateAllowedTypes(contentType);
    }

    private boolean evaluateAllowedTypes(final String contentType) {
        final String baseType = parseBaseType(contentType);
        boolean found = false;

        if (baseType != null) {
            final String normalizedActual = baseType.toLowerCase(Locale.ROOT);
            for (final String normalizedAllowed : normalizedAllowedTypes) {
                if (typeMatches(normalizedAllowed, normalizedActual)) {
                    log.trace("Content type '{}' matched allowed type '{}'.", baseType, normalizedAllowed);
                    found = true;
                }
            }
        }

        if (!found) {
            log.debug("Content type '{}' did not match any allowed type.", contentType);
        }

        return found;
    }

    /** Strips parameters; returns {@code null} when there is no {@code /}. */
    private static String parseBaseType(final String contentType) {
        final int semicolonIndex = contentType.indexOf(';');
        final String withoutParams = (semicolonIndex >= 0 ? contentType.substring(0, semicolonIndex) : contentType).trim();
        return withoutParams.contains("/") ? withoutParams : null;
    }

    /** Both arguments are lowercased; supports {@code *}{@code /*} and {@code type/*}. */
    private static boolean typeMatches(final String normalizedAllowed, final String normalizedActual) {
        if (WILDCARD_ALL.equals(normalizedAllowed)) {
            return true;
        }
        final int slash = normalizedAllowed.indexOf('/');
        return slash >= 0
            && normalizedActual.startsWith(normalizedAllowed.substring(0, slash + 1))
            && (WILDCARD.equals(normalizedAllowed.substring(slash + 1)) || normalizedAllowed.equals(normalizedActual));
    }
}
