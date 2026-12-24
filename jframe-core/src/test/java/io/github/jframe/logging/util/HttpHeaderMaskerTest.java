package io.github.jframe.logging.util;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * Unit tests for {@link HttpHeaderMasker}.
 */
@DisplayName("Logging - HttpHeaderMasker")
class HttpHeaderMaskerTest extends UnitTest {

    private final PasswordMasker passwordMasker = new PasswordMasker(List.of("password", "apiKey"));

    @Test
    @DisplayName("Should mask credential headers regardless of fields-to-mask")
    void shouldMaskCredentialHeaders() {
        // Given / When / Then: credential headers are fully masked, case-insensitively
        assertThat(HttpHeaderMasker.mask("Authorization", "Bearer abc", passwordMasker), is("***"));
        assertThat(HttpHeaderMasker.mask("proxy-authorization", "Basic abc", passwordMasker), is("***"));
        assertThat(HttpHeaderMasker.mask("Cookie", "SESSION=abc", passwordMasker), is("***"));
        assertThat(HttpHeaderMasker.mask("Set-Cookie", "SESSION=abc; HttpOnly", passwordMasker), is("***"));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "X-Api-Key",
            "Api-Key",
            "X-Auth-Token",
            "X-Access-Token",
            "Private-Token",
            "X-CSRF-Token",
            "X-XSRF-Token",
            "X-Amz-Security-Token"
        }
    )
    @DisplayName("Should mask widely used credential headers regardless of case")
    void shouldMaskWidelyUsedCredentialHeaders(final String name) {
        // Given: A credential header that is not a configured field to mask

        // When / Then: The value is fully masked in any case
        assertThat(HttpHeaderMasker.mask(name, "abc", passwordMasker), is("***"));
        assertThat(HttpHeaderMasker.mask(name.toLowerCase(Locale.ROOT), "abc", passwordMasker), is("***"));
        assertThat(HttpHeaderMasker.mask(name.toUpperCase(Locale.ROOT), "abc", passwordMasker), is("***"));
    }

    @Test
    @DisplayName("Should keep header whose name only contains a credential header name")
    void shouldKeepHeaderContainingCredentialHeaderName() {
        // Given / When / Then: Only exact names are masked by default
        assertThat(HttpHeaderMasker.mask("X-Api-Key-Id", "abc", passwordMasker), is("abc"));
    }

    @Test
    @DisplayName("Should mask header whose name is a configured field to mask")
    void shouldMaskHeaderNamedAfterConfiguredField() {
        // Given / When / Then: header names matching fields-to-mask are masked
        assertThat(HttpHeaderMasker.mask("X-ApiKey", "abc", passwordMasker), is("***"));
    }

    @Test
    @DisplayName("Should keep other headers but mask embedded passwords")
    void shouldKeepOtherHeaders() {
        // Given / When / Then: non-sensitive headers pass through the password masker only
        assertThat(HttpHeaderMasker.mask("Content-Type", "application/json", passwordMasker), is("application/json"));
        assertThat(HttpHeaderMasker.mask("X-Auth", "user=a&password=b", passwordMasker), is("user=a&password=***"));
    }
}
