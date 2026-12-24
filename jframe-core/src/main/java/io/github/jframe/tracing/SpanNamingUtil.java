package io.github.jframe.tracing;

/** Builds OpenTelemetry span names. */
public final class SpanNamingUtil {

    private static final String SUBCLASS_SUFFIX = "_Subclass";

    private SpanNamingUtil() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Strips the Quarkus {@code _Subclass} and CGLIB {@code $...} proxy suffixes.
     *
     * @param simpleClassName the simple class name
     * @return the name without proxy suffixes
     */
    public static String resolveClassName(final String simpleClassName) {
        String name = simpleClassName;
        final int dollarIndex = name.indexOf('$');
        if (dollarIndex > 0) {
            name = name.substring(0, dollarIndex);
        }
        if (name.endsWith(SUBCLASS_SUFFIX)) {
            name = name.substring(0, name.length() - SUBCLASS_SUFFIX.length());
        }
        return name;
    }

    /**
     * Returns {@code customName}, or {@code ClassName.methodName} when it is {@code null} or empty.
     *
     * @param className  the proxy-stripped class name
     * @param methodName the method name
     * @param customName the custom name, may be {@code null}
     * @return the span name
     */
    public static String resolveSpanName(final String className, final String methodName, final String customName) {
        if (customName != null && !customName.isEmpty()) {
            return customName;
        }
        return className + "." + methodName;
    }
}
