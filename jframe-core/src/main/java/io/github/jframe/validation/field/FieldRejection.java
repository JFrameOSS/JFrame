package io.github.jframe.validation.field;

import io.github.jframe.validation.ValidationResult;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

import org.apache.commons.lang3.StringUtils;

/**
 * Fluently rejects a field; evaluation stops at the first matching clause.
 *
 * <pre>
 * validationResult.rejectField("houseNumber", "13-a")
 * .whenNull()
 * .orWhen(h -&gt; h.contains("a"))
 * .orWhen(h -&gt; h.length() &gt; 10);
 * </pre>
 *
 * <p>Without an explicit code, {@code whenNull} uses {@code required} and all other clauses {@code invalid}.
 *
 * @param <T> the type of the value
 */
public class FieldRejection<T> {

    public static final String REQUIRED = "required";
    public static final String INVALID = "invalid";
    private final ValidationResult validationResult;
    private final String field;
    private final T actual;

    private boolean mustEvaluate = true;

    /** Creates a rejection for the {@code actual} value of {@code field}. */
    public FieldRejection(final ValidationResult validationResult, final String field, final T actual) {
        this.validationResult = validationResult;
        this.field = field;
        this.actual = actual;
    }

    /** Syntactic sugar for readable chains; does nothing. */
    public FieldRejection<T> or() {
        return this;
    }

    /** Rejects with {@code required} when the value is {@code null}. */
    public FieldRejection<T> whenNull() {
        return whenNull(REQUIRED);
    }

    /** Rejects with {@code code} when the value is {@code null}. */
    public FieldRejection<T> whenNull(final String code) {
        return when(Objects::isNull, code);
    }

    /** Rejects when {@code null} or blank text; other types are only checked for {@code null}. */
    public FieldRejection<T> whenNullOrBlank(final String code) {
        return when(value -> value == null || value instanceof final CharSequence text && StringUtils.isBlank(text), code);
    }

    /** Rejects with {@code invalid} when the value matches. */
    public FieldRejection<T> when(final Predicate<T> predicate) {
        return when(predicate, INVALID);
    }

    /** Rejects with {@code invalid} when the mapped value matches. */
    public <R> FieldRejection<T> when(final Function<T, R> function, final Predicate<R> predicate) {
        return when(function, predicate, INVALID);
    }

    /** Rejects with {@code code} when the mapped value matches. */
    public <R> FieldRejection<T> when(final Function<T, R> function, final Predicate<R> predicate, final String code) {
        return when(value -> predicate.test(function.apply(value)), code);
    }

    /** Rejects with {@code code} when the value matches. */
    public FieldRejection<T> when(final Predicate<T> predicate, final String code) {
        if (mustEvaluate && predicate.test(actual)) {
            mustEvaluate = false;
            validationResult.rejectValue(field, code);
        }

        return this;
    }

    /** Rejects with {@code invalid} when the value matches. */
    public FieldRejection<T> orWhen(final Predicate<T> predicate) {
        return when(predicate);
    }

    /** Rejects with {@code code} when the value matches. */
    public FieldRejection<T> orWhen(final Predicate<T> predicate, final String code) {
        return when(predicate, code);
    }

    /** Rejects with {@code invalid} when the mapped value matches. */
    public <R> FieldRejection<T> orWhen(final Function<T, R> function, final Predicate<R> predicate) {
        return when(function, predicate, INVALID);
    }

    /** Rejects with {@code code} when the mapped value matches. */
    public <R> FieldRejection<T> orWhen(final Function<T, R> function, final Predicate<R> predicate, final String code) {
        return when(function, predicate, code);
    }
}
