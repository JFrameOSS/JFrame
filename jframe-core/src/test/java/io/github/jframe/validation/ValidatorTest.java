package io.github.jframe.validation;

import io.github.jframe.exception.core.ValidationException;
import io.github.support.UnitTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests for the validate-and-throw calls of {@link Validator}. */
@DisplayName("Validation Framework - Validator")
public class ValidatorTest extends UnitTest {

    private static final String VALID_NAME = "Jane";
    private static final String BLANK_NAME = " ";
    private static final String REQUIRED = "REQUIRED";

    private final Validator<String> validator = (name, result) -> result.rejectValueIf(name.isBlank(), "name", REQUIRED);

    @Test
    @DisplayName("Should throw with the validation errors when object is invalid")
    public void shouldThrowWhenObjectIsInvalid() {
        // Given: A validator that rejects blank names

        // When: Validating a blank name
        final ValidationException exception = assertThrows(
            ValidationException.class,
            () -> validator.validateAndThrow(BLANK_NAME)
        );

        // Then: The exception carries the validation error
        assertThat(exception.getValidationResult().getErrors(), contains(hasProperty("code", is(equalTo(REQUIRED)))));
    }

    @Test
    @DisplayName("Should not throw when object is valid")
    public void shouldNotThrowWhenObjectIsValid() {
        // Given: A validator that rejects blank names

        // When: Validating a non-blank name
        // Then: Nothing is thrown
        assertDoesNotThrow(() -> validator.validateAndThrow(VALID_NAME));
    }

    @Test
    @DisplayName("Should throw with the supplied result when object is invalid")
    public void shouldThrowWithSuppliedResultWhenObjectIsInvalid() {
        // Given: An empty supplied result
        final ValidationResult suppliedResult = new ValidationResult();

        // When: Validating a blank name with the supplied result
        final ValidationException exception = assertThrows(
            ValidationException.class,
            () -> validator.validateAndThrow(BLANK_NAME, suppliedResult)
        );

        // Then: The exception carries the supplied result, including the validation error
        assertThat(exception.getValidationResult(), is(sameInstance(suppliedResult)));
        assertThat(suppliedResult.getErrors(), contains(hasProperty("code", is(equalTo(REQUIRED)))));
    }

    @Test
    @DisplayName("Should not throw with a supplied result when object is valid")
    public void shouldNotThrowWithSuppliedResultWhenObjectIsValid() {
        // Given: An empty supplied result
        final ValidationResult suppliedResult = new ValidationResult();

        // When: Validating a non-blank name with the supplied result
        // Then: Nothing is thrown
        assertDoesNotThrow(() -> validator.validateAndThrow(VALID_NAME, suppliedResult));
    }

    @Test
    @DisplayName("Should throw when supplied result already has errors and object is valid")
    public void shouldThrowWhenSuppliedResultAlreadyHasErrors() {
        // Given: A supplied result that already holds an error
        final ValidationError existingError = new ValidationError("EXISTING");
        final ValidationResult suppliedResult = new ValidationResult();
        suppliedResult.addError(existingError);

        // When: Validating a non-blank name with the supplied result
        final ValidationException exception = assertThrows(
            ValidationException.class,
            () -> validator.validateAndThrow(VALID_NAME, suppliedResult)
        );

        // Then: The exception carries the existing error
        assertThat(exception.getValidationResult().getErrors(), contains(existingError));
    }
}
