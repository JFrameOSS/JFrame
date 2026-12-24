package io.github.jframe.exception;

import java.util.Arrays;
import java.util.List;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * {@link ApiStatus} is a drop-in replacement for {@link Response.Status}.
 */
@DisplayName("Unit Test - ApiStatus parity with JAX-RS")
class ApiStatusParityTest {

    @Test
    @DisplayName("Should define the same constants as JAX-RS")
    void shouldDefineSameConstantsWhenComparedWithJaxRs() {
        // Given: The JAX-RS constant names
        final List<String> expected = Arrays.stream(Response.Status.values()).map(Enum::name).toList();

        // When: Listing the ApiStatus constant names
        final List<String> actual = Arrays.stream(ApiStatus.values()).map(Enum::name).toList();

        // Then: Names are identical
        assertThat(actual, is(equalTo(expected)));
    }

    @ParameterizedTest
    @EnumSource(Response.Status.class)
    @DisplayName("Should resolve each JAX-RS code to the same constant and reason phrase")
    void shouldResolveSameConstantWhenCodeIsKnown(final Response.Status expected) {
        // Given: A status code known to JAX-RS
        // When: Resolving it
        final ApiStatus actual = ApiStatus.fromStatusCode(expected.getStatusCode());

        // Then: Name, code and reason phrase match
        assertThat(actual, is(ApiStatus.valueOf(expected.name())));
        assertThat(actual.getStatusCode(), is(expected.getStatusCode()));
        assertThat(actual.getReasonPhrase(), is(equalTo(expected.getReasonPhrase())));
    }

    @ParameterizedTest
    @ValueSource(
        ints = {
            -1,
            0,
            299,
            999
        }
    )
    @DisplayName("Should return null for an unknown code")
    void shouldReturnNullWhenCodeIsUnknown(final int code) {
        // Given: A status code without a constant
        // When / Then: No status is resolved
        assertThat(ApiStatus.fromStatusCode(code), is(nullValue()));
    }
}
