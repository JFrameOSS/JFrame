package io.github.jframe.datasource.search.fields;

import io.github.support.UnitTest;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Unit Test - UuidField")
class UuidFieldTest extends UnitTest {

    @ParameterizedTest
    @ValueSource(
        strings = {
            "123e4567-e89b-12d3-a456-426614174000",
            "123E4567-E89B-12D3-A456-426614174000"
        }
    )
    @DisplayName("Should parse UUID value, inverted when prefixed with '!'")
    void shouldParseValueAndInversion(final String value) {
        // Given: A valid value

        // When: Creating the field with and without prefix
        final UuidField field = new UuidField("id", value);
        final UuidField inverted = new UuidField("id", "!" + value);

        // Then: Both hold the parsed value and only the prefixed one is inverse
        assertThat(field.getValue(), is(equalTo(UUID.fromString(value))));
        assertThat(field.isInverse(), is(false));
        assertThat(inverted.getValue(), is(equalTo(UUID.fromString(value))));
        assertThat(inverted.isInverse(), is(true));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
        strings = {
            "  ",
            "!",
            "!!123e4567-e89b-12d3-a456-426614174000",
            "bogus",
            "!bogus",
            "1-1-1-1-1",
            " 123e4567-e89b-12d3-a456-426614174000",
            "123e4567-e89b-12d3-a456-4266141740000"
        }
    )
    @DisplayName("Should throw when value is null, blank or malformed")
    void shouldThrowWhenValueIsMissingOrMalformed(final String value) {
        // Given: A missing or malformed value

        // When: Creating the field
        final InvalidFieldValueException exception = assertThrows(InvalidFieldValueException.class, () -> new UuidField("id", value));

        // Then: The raw value is reported
        assertThat(exception.getRejectedValue(), is(equalTo(value)));
    }
}
