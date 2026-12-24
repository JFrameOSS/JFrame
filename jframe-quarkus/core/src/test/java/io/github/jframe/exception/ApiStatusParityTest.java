package io.github.jframe.exception;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

/**
 * {@link ApiStatus} is a drop-in replacement for {@link Response.Status}.
 */
@DisplayName("Unit Test - ApiStatus parity with JAX-RS")
class ApiStatusParityTest {

    @Test
    @DisplayName("Should define the same constants as JAX-RS plus UNPROCESSABLE_CONTENT")
    void shouldDefineSameConstantsWhenComparedWithJaxRs() {
        // Given: The JAX-RS constant names and the one status it lacks, in numeric order
        final List<String> expected = Arrays.stream(Response.Status.values()).map(Enum::name).collect(Collectors.toList());
        expected.add(expected.indexOf("PRECONDITION_REQUIRED"), "UNPROCESSABLE_CONTENT");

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
        final ApiStatus actual = ApiStatus.fromStatusCode(expected.getStatusCode()).orElseThrow();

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
    @DisplayName("Should return empty for an unknown code")
    void shouldReturnEmptyWhenCodeIsUnknown(final int code) {
        // Given: A status code without a constant
        // When / Then: No status is resolved
        assertThat(ApiStatus.fromStatusCode(code), is(Optional.empty()));
    }
}
