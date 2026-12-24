package io.github.jframe.validation;

import io.github.jframe.exception.core.ValidationException;
import io.github.jframe.validation.field.FieldRejection;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.builder.ReflectionToStringBuilder;

import static java.util.Collections.unmodifiableList;
import static org.apache.commons.lang3.builder.ToStringStyle.SHORT_PREFIX_STYLE;

/** Validation errors of an object; unlike Spring's {@code Errors}, not bound to the target. */
@SuppressWarnings("PMD.TooManyMethods")
public class ValidationResult implements Serializable {

    /** The serial version UID. */
    @Serial
    private static final long serialVersionUID = 6587801940281589895L;

    private static final String NESTED_PATH_SEPARATOR = ".";

    private final Deque<String> nestedPathStack = new ArrayDeque<>();
    private final List<ValidationError> errors = new ArrayList<>();

    /** Returns the current nested path, empty when none. */
    public String getNestedPath() {
        final String nestedPath = this.nestedPathStack.peek();
        return StringUtils.defaultString(nestedPath);
    }

    /** Pushes {@code path}, relative to the current nested path. */
    public void pushNestedPath(final String path) {
        this.nestedPathStack.push(toNestedPath(path));
    }

    /** Pushes the indexed {@code path}, such as {@code items[0]}. */
    public void pushNestedPath(final String path, final int index) {
        this.nestedPathStack.push(toNestedPath(path) + '[' + index + ']');
    }

    /**
     * Removes the last pushed nested path.
     *
     * @throws IllegalStateException when there is none
     */
    public void popNestedPath() {
        if (this.nestedPathStack.poll() == null) {
            throw new IllegalStateException("Cannot pop nested path: no nested path on stack");
        }
    }

    private String toNestedPath(final String path) {
        final String nestedPath = getNestedPath();
        return nestedPath.isEmpty() ? String.valueOf(path) : nestedPath + NESTED_PATH_SEPARATOR + path;
    }

    /** Returns whether there are errors. */
    public boolean hasErrors() {
        return !this.errors.isEmpty();
    }

    /**
     * Throws if this validation result contains errors.
     *
     * @throws ValidationException carrying this validation result, if it contains errors
     */
    public void throwIfInvalid() {
        if (hasErrors()) {
            throw new ValidationException(this);
        }
    }

    /** Returns the errors, unmodifiable. */
    public List<ValidationError> getErrors() {
        return unmodifiableList(this.errors);
    }

    /** Adds an error without a field. */
    public void reject(final String code) {
        addError(new ValidationError(code));
    }

    /** Calls {@link #reject} when {@code expr} is {@code true}. */
    public void rejectIf(final boolean expr, final String code) {
        if (expr) {
            reject(code);
        }
    }

    /** Calls {@link #reject} when {@code actual} matches. */
    public <T> void rejectIf(final T actual, final Predicate<? super T> predicate, final String code) {
        rejectIf(predicate.test(actual), code);
    }

    /** Rejects the current nested path. */
    public void rejectValue(final String code) {
        rejectValue(null, code);
    }

    /** Rejects {@code field} within the current nested path. */
    public void rejectValue(final String field, final String code) {
        final String path = StringUtils.isNotBlank(field) ? toNestedPath(field) : getNestedPath();
        if (path.isEmpty()) {
            reject(code);
        } else {
            addError(new ValidationError(path, code));
        }
    }

    /** Rejects the current nested path when {@code expr} is {@code true}. */
    public void rejectValueIf(final boolean expr, final String code) {
        if (expr) {
            rejectValue(code);
        }
    }

    /** Rejects the current nested path when {@code actual} matches. */
    public <T> void rejectValueIf(final T actual, final Predicate<? super T> predicate, final String code) {
        rejectValueIf(predicate.test(actual), code);
    }

    /** Rejects {@code field} when {@code expr} is {@code true}. */
    public void rejectValueIf(final boolean expr, final String field, final String code) {
        if (expr) {
            rejectValue(field, code);
        }
    }

    /** Rejects {@code field} when {@code actual} matches. */
    public <T> void rejectValueIf(final T actual, final Predicate<? super T> predicate, final String field, final String code) {
        rejectValueIf(predicate.test(actual), field, code);
    }

    /**
     * Starts a fluent {@link FieldRejection} of {@code field}.
     *
     * @param field  the field name
     * @param actual the value to evaluate
     * @param <T>    the type of the value
     * @return a new field rejection
     */
    public <T> FieldRejection<T> rejectField(final String field, final T actual) {
        return new FieldRejection<>(this, field, actual);
    }

    /** Adds the error. */
    public void addError(final ValidationError error) {
        this.errors.add(error);
    }

    /** Adds the errors. */
    public void addAllErrors(final List<ValidationError> errors) {
        this.errors.addAll(errors);
    }

    /** Adds all errors of {@code validationResult}. */
    public void addAllErrors(final ValidationResult validationResult) {
        this.errors.addAll(validationResult.getErrors());
    }

    @Override
    public String toString() {
        return ReflectionToStringBuilder.toString(this, SHORT_PREFIX_STYLE);
    }
}
