package io.github.jframe.validation.field;

import io.github.jframe.validation.ValidationResult;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

import org.apache.commons.lang3.StringUtils;

/**
 * Reject a field based on a few conditions.
 *
 * <p>For instance:
 *
 * <pre>
 * new FieldRejection(validationResult, "houseNumber", "13-a")
 * .whenNull()
 * .orWhen(h -&gt; h.contains("a"))
 * .orWhen(h -&gt; h.length() &gt; 10);
 * </pre>
 *
 * <p>If used with the ValidationResult class this will look like:
 *
 * <pre>
 * validationResult.rejectField("houseNumber", "13-a")
 * .whenNull()
 * .orWhen(h -&gt; h.contains("a'))
 * .orWhen(h -&gt; h.length() &gt; 10);
 * </pre>
 *
 * <p>The rejections without <code>code</code> parameters have the value <code>invalid</code>,
 * except the <code>whenNull()</code>, this has the <code>required</code> code value.
 *
 * <p>The chain will stop evaluating the rejection clauses after the first matching clause. In the
 * examples above the chain will not evaluate the length of the house number.
 *
 * @param <T> The factory of the value to evaluate.
 */
public class FieldRejection<T> {

    public static final String REQUIRED = "required";
    public static final String INVALID = "invalid";
    private final ValidationResult validationResult;
    private final String field;
    private final T actual;

    private boolean mustEvaluate = true;

    /**
     * Construct a new field rejection.
     *
     * @param validationResult The validation result.
     * @param field            The field name (property name).
     * @param actual           The field's value.
     */
    public FieldRejection(final ValidationResult validationResult, final String field, final T actual) {
        this.validationResult = validationResult;
        this.field = field;
        this.actual = actual;
    }

    /**
     * Syntactic sugar, allows the use of <code>or().when(...).or().when(...)</code> syntaxis.
     *
     * @return The current field rejection.
     */
    public FieldRejection<T> or() {
        return this;
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with the error code
     * <code>invalid</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> or(final Predicate<T> predicate) {
        return when(predicate);
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with supplied the error
     * code <code>code</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> or(final Predicate<T> predicate, final String code) {
        return when(predicate, code);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * the error code <code>invalid</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> or(final Function<T, R> function, final Predicate<R> predicate) {
        return when(function, predicate, INVALID);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * supplied the error code <code>code</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> or(final Function<T, R> function, final Predicate<R> predicate, final String code) {
        return when(function, predicate, code);
    }

    /**
     * Rejects the field when the <code>actual</code> is <code>null</code>. This will reject the field with the error code
     * <code>required</code>.
     *
     * @return The current field rejection.
     */
    public FieldRejection<T> whenNull() {
        return whenNull(REQUIRED);
    }

    /**
     * Rejects the field when the <code>actual</code> is <code>null</code>. This will reject the field with supplied the error code
     * <code>code</code>.
     *
     * @param code The error code to set if the actual value is <code>null</code>.
     * @return The current field rejection.
     */
    public FieldRejection<T> whenNull(final String code) {
        return when(Objects::isNull, code);
    }

    /**
     * Rejects the field with <code>code</code> when the value is <code>null</code> or blank text. Other types are only checked for
     * <code>null</code>.
     *
     * @param code The error code to set.
     * @return The current field rejection.
     */
    public FieldRejection<T> whenNullOrBlank(final String code) {
        return when(value -> value == null || value instanceof final CharSequence text && StringUtils.isBlank(text), code);
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with the error code
     * <code>invalid</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> when(final Predicate<T> predicate) {
        return when(predicate, INVALID);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * the error code <code>invalid</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> when(final Function<T, R> function, final Predicate<R> predicate) {
        return when(function, predicate, INVALID);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * supplied the error code <code>code</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> when(final Function<T, R> function, final Predicate<R> predicate, final String code) {
        return when(value -> predicate.test(function.apply(value)), code);
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with supplied the error
     * code <code>code</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> when(final Predicate<T> predicate, final String code) {
        if (mustEvaluate && predicate.test(actual)) {
            mustEvaluate = false;
            validationResult.rejectValue(field, code);
        }

        return this;
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with the error code
     * <code>invalid</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> orWhen(final Predicate<T> predicate) {
        return when(predicate);
    }

    /**
     * Rejects the field when the <code>predicate</code> evaluates to <code>true</code>. This will reject the field with supplied the error
     * code <code>code</code>.
     *
     * @param predicate The predicate to use.
     * @return The current field rejection.
     */
    public FieldRejection<T> orWhen(final Predicate<T> predicate, final String code) {
        return when(predicate, code);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * the error code <code>invalid</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> orWhen(final Function<T, R> function, final Predicate<R> predicate) {
        return when(function, predicate, INVALID);
    }

    /**
     * Rejects the field when the <code>predicate</code> matches the result of the <code>function</code>. This will reject the field with
     * supplied the error code <code>code</code>.
     *
     * @param function  The function to apply to the <code>actual</code> value.
     * @param predicate The predicate to use against the return value of the <code>function</code>.
     * @return The current field rejection.
     */
    public <R> FieldRejection<T> orWhen(final Function<T, R> function, final Predicate<R> predicate, final String code) {
        return when(function, predicate, code);
    }
}
