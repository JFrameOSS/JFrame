package io.github.jframe.logging.util;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;

import java.net.URI;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * Unit tests for {@link HttpUriMasker}.
 */
@DisplayName("Logging - HttpUriMasker")
class HttpUriMaskerTest extends UnitTest {

    private final PasswordMasker passwordMasker = new PasswordMasker(List.of("pinCode", "contraseña"));

    @ParameterizedTest
    @CsvSource(
        {
            "https://user:pw@example.com:8443/a/b?page=1#top, https://example.com:8443/a/b?page=1#top",
            "https://user@example.com, https://example.com",
            "https://us%40er:p%2Fw@example.com/a, https://example.com/a",
            "https://user:pw@[2001:db8::1]:8443/a, https://[2001:db8::1]:8443/a",
            "https://user:pw@my_host:8080/a, https://my_host:8080/a",
            "https://user:p@w@example.com/a, https://example.com/a",
            "//user:pw@example.com/a, //example.com/a",
            "jdbc:postgresql://user:pw@db/app?password=x&ssl=true, jdbc:postgresql://db/app?password=***&ssl=true"
        }
    )
    @DisplayName("Should remove user info and keep the rest of the URI")
    void shouldRemoveUserInfo(final String uri, final String expected) {
        // Given: A URI with credentials in its authority

        // When: Masking the URI
        final String masked = HttpUriMasker.mask(URI.create(uri), passwordMasker);

        // Then: Only the credentials are gone
        assertThat(masked, is(equalTo(expected)));
    }

    @ParameterizedTest
    @CsvSource(
        {
            "https://example.com/a?token=abc&page=1#top, https://example.com/a?token=***&page=1#top",
            "https://example.com?sig=abc, https://example.com?sig=***",
            "/a?token=abc, /a?token=***",
            "?token=abc, ?token=***",
            "mailto:user@example.com?token=abc, mailto:user@example.com?token=***"
        }
    )
    @DisplayName("Should mask sensitive query values in absolute, relative and opaque URIs")
    void shouldMaskQueryOfUri(final String uri, final String expected) {
        // Given: A URI with a sensitive query parameter

        // When: Masking the URI
        final String masked = HttpUriMasker.mask(URI.create(uri), passwordMasker);

        // Then: Only the sensitive value is masked
        assertThat(masked, is(equalTo(expected)));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "https://example.com:8443/a%20b/@me;v=1?q=a%26b+c&email=a@b.c#frag?token=abc",
            "https://[2001:db8::1]/a",
            "https://example.com/a?",
            "https://example.com/https://a@b/c",
            "a//b@c/d",
            "/a//b@c/d",
            "mailto:user@example.com",
            "urn:isbn:123",
            ""
        }
    )
    @DisplayName("Should keep URI without credentials unchanged")
    void shouldKeepUriWithoutCredentials(final String uri) {
        // Given: A URI without user info or sensitive parameters

        // When: Masking the URI
        final String masked = HttpUriMasker.mask(URI.create(uri), passwordMasker);

        // Then: Nothing changes
        assertThat(masked, is(equalTo(uri)));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "access_token",
            "refresh_token",
            "id_token",
            "token",
            "api_key",
            "apikey",
            "api-key",
            "client_secret",
            "secret",
            "password",
            "signature",
            "sig",
            "x-amz-signature",
            "x-amz-credential",
            "x-amz-security-token",
            "x-goog-signature",
            "x-goog-credential",
            "pinCode",
            "userPinCode"
        }
    )
    @DisplayName("Should mask default and configured parameters regardless of case")
    void shouldMaskSensitiveParameters(final String name) {
        // Given: The parameter name in upper case
        final String upperName = name.toUpperCase(Locale.ROOT);

        // When: Masking a query with both spellings
        final String masked = HttpUriMasker.maskQuery(name + "=abc&page=1&" + upperName + "=def", passwordMasker);

        // Then: Both values are masked, names and order are kept
        assertThat(masked, is(equalTo(name + "=***&page=1&" + upperName + "=***")));
    }

    @ParameterizedTest
    @CsvSource(
        {
            "token=a&x=1&token=b, token=***&x=1&token=***",
            "access%5Ftoken=abc, access%5Ftoken=***",
            "%74oken=abc, %74oken=***",
            "contrase%C3%B1a=abc, contrase%C3%B1a=***",
            "token=a%26b%3Dc&x=1, token=***&x=1",
            "token=a=b==&x=1, token=***&x=1",
            "token=&x=1, token=***&x=1",
            "token=%zz&x=%, token=***&x=%",
            "%pin%43ode%zz=abc, %pin%43ode%zz=***"
        }
    )
    @DisplayName("Should mask whole value when parameter is repeated, encoded or malformed")
    void shouldMaskWholeValue(final String query, final String expected) {
        // Given: A raw query with a sensitive parameter

        // When: Masking the query
        final String masked = HttpUriMasker.maskQuery(query, passwordMasker);

        // Then: No part of the sensitive value is left
        assertThat(masked, is(equalTo(expected)));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "",
            "token",
            "&&a=1&",
            "=abc",
            "tokens=5&design=x&page_token_count=1",
            "q=a%26token%3Db",
            "100%=yes&%zz=1&%4=2"
        }
    )
    @DisplayName("Should keep query without sensitive values unchanged")
    void shouldKeepQueryWithoutSensitiveValues(final String query) {
        // Given: A raw query without sensitive values

        // When: Masking the query
        final String masked = HttpUriMasker.maskQuery(query, passwordMasker);

        // Then: Nothing changes
        assertThat(masked, is(equalTo(query)));
    }

    @Test
    @DisplayName("Should return null when query is null")
    void shouldReturnNullWhenQueryIsNull() {
        // Given / When / Then: An absent query stays absent
        assertThat(HttpUriMasker.maskQuery(null, passwordMasker), is(nullValue()));
    }
}
