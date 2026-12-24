package io.github.jframe.datasource.search.fields;

import io.github.support.UnitTest;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Unit Test - DecimalField")
class DecimalFieldTest extends UnitTest {

    @ParameterizedTest
    @ValueSource(
        strings = {
            "12",
            "12.5",
            "-12.5",
            "+12.5",
            "0.10",
            "12.500"
        }
    )
    @DisplayName("Should parse decimal value, inverted when prefixed with '!'")
    void shouldParseValueAndInversion(final String value) {
        // Given: A valid value

        // When: Creating the field with and without prefix
        final DecimalField field = new DecimalField("price", value);
        final DecimalField inverted = new DecimalField("price", "!" + value);

        // Then: Both hold the parsed value and only the prefixed one is inverse
        assertThat(field.getValue(), is(equalTo(new BigDecimal(value))));
        assertThat(field.isInverse(), is(false));
        assertThat(inverted.getValue(), is(equalTo(new BigDecimal(value))));
        assertThat(inverted.isInverse(), is(true));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
        strings = {
            "  ",
            "!",
            "!!1",
            "bogus",
            "!bogus",
            "1e5",
            "1E-5",
            "--1",
            ".5",
            "5.",
            "1,5",
            " 1"
        }
    )
    @DisplayName("Should throw when value is null, blank or malformed")
    void shouldThrowWhenValueIsMissingOrMalformed(final String value) {
        // Given: A missing or malformed value

        // When: Creating the field
        final InvalidFieldValueException exception = assertThrows(InvalidFieldValueException.class, () -> new DecimalField("price", value));

        // Then: The raw value is reported
        assertThat(exception.getRejectedValue(), is(equalTo(value)));
    }
}
