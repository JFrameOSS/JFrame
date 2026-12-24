package io.github.jframe.tracing;

import java.util.Set;

/** Decides which methods are not traced. */
public final class MethodExclusionRules {

    /** Well-known Java object methods that are always excluded. */
    public static final Set<String> EXCLUDED_NAMES = Set.of("toString", "hashCode", "equals", "clone");

    private MethodExclusionRules() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Excludes {@link #EXCLUDED_NAMES} and configured names, the latter ignoring the case of {@code methodName}.
     *
     * @param methodName            the simple method name
     * @param configExcludedMethods configured names, lowercase
     * @return whether the method is excluded
     */
    public static boolean isExcluded(final String methodName, final Set<String> configExcludedMethods) {
        return EXCLUDED_NAMES.contains(methodName)
            || (!configExcludedMethods.isEmpty() && configExcludedMethods.contains(methodName.toLowerCase()));
    }
}
