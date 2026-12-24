package io.github.jframe.logging.ecs;

import lombok.experimental.UtilityClass;

import java.util.Collection;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.MDC;

import static java.util.Objects.nonNull;
import static java.util.stream.Collectors.joining;
import static org.apache.commons.lang3.StringUtils.isBlank;

/** ECS log fields, kept in the MDC until cleared. */
@UtilityClass
public class EcsFields {

    /** Sets {@code field} to {@code value}. */
    public static EcsField tag(final EcsField field, final Enum<?> value) {
        return tag(field, value.toString());
    }

    /** Sets {@code field} to {@code value}. */
    public static EcsField tag(final EcsField field, final int value) {
        return tag(field, Integer.toString(value));
    }

    /** Sets {@code field} to {@code value}. */
    public static EcsField tag(final EcsField field, final long value) {
        return tag(field, String.valueOf(value));
    }

    /** Sets {@code field}; a blank value clears it. */
    public static EcsField tag(final EcsField field, final String value) {
        if (isBlank(value)) {
            clear(field);
        } else {
            MDC.put(field.getKey(), value);
        }
        return field;
    }

    /** Sets {@code field} to {@code ['a', 'b']}; no values clears it. */
    public static EcsField tag(final EcsField field, final Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return tag(field, (String) null);
        }

        final String value = values.stream()
            .map(item -> String.format("'%s'", item))
            .collect(joining(", ", "[", "]"));
        return tag(field, value);
    }

    /** Sets {@code field} until closed. */
    public static AutoCloseableEcsField tagCloseable(final EcsField field, final Enum<?> value) {
        return tagCloseable(field, value.toString());
    }

    /** Sets {@code field} until closed. */
    public static AutoCloseableEcsField tagCloseable(final EcsField field, final int value) {
        return tagCloseable(field, Integer.toString(value));
    }

    /** Sets {@code field} until closed. */
    public static AutoCloseableEcsField tagCloseable(final EcsField field, final long value) {
        return tagCloseable(field, String.valueOf(value));
    }

    /** Sets {@code field} until closed. */
    public static AutoCloseableEcsField tagCloseable(final EcsField field, final String value) {
        return new AutoCloseableEcsFieldImpl(tag(field, value));
    }

    /** Sets {@code field} until closed. */
    public static AutoCloseableEcsField tagCloseable(
        final EcsField field, final Collection<String> values) {
        return new AutoCloseableEcsFieldImpl(tag(field, values));
    }

    /** Returns the value of {@code field}, or {@code null}. */
    public static String get(final EcsField field) {
        return getOrDefault(field, null);
    }

    /** Returns the value of {@code field}, or {@code defaultValue} when empty. */
    public static String getOrDefault(final EcsField field, final String defaultValue) {
        return StringUtils.defaultIfEmpty(MDC.get(field.getKey()), defaultValue);
    }

    /** Removes {@code field}. */
    public static void clear(final EcsField field) {
        MDC.remove(field.getKey());
    }

    /** Removes {@code fields}. */
    public static void clear(final EcsField... fields) {
        for (final EcsField field : fields) {
            clear(field);
        }
    }

    /** Removes all fields. */
    public static void clear() {
        MDC.clear();
    }

    /** Returns all fields except the log type as {@code key="value"} pairs. */
    public static String getValuesAsLogString() {
        final StringBuilder result = new StringBuilder();
        final Map<String, String> contextMap = MDC.getCopyOfContextMap();
        if (contextMap != null) {
            contextMap.forEach(
                (key, value) -> {
                    if (!key.equals(EcsFieldNames.LOG_TYPE.getKey())) {
                        result.append(' ').append(key).append("=\"").append(value).append('"');
                    }
                }
            );
        }

        return result.toString();
    }

    /** Replaces the fields with those of {@code logContext}, if not {@code null}. */
    public static void populateFromContext(final MdcLogContext logContext) {
        if (nonNull(logContext)) {
            MDC.setContextMap(logContext.getContextMap());
        }
    }

    /** Copies this thread's fields, for use in another thread. */
    public static MdcLogContext getMdcContext() {
        return new MdcLogContext();
    }
}
