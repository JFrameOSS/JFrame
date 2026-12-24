package io.github.jframe.logging.util;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '~',
        value = {
            "Circular redirect to 'http://h/a?token=abc&page=1' | Circular redirect to 'http://h/a?token=***&page=1'",
            "Circular redirect to 'http://h/a?token=abc' | Circular redirect to 'http://h/a?token=***'",
            "GET \"http://h/a?token=abc\": refused | GET \"http://h/a?token=***\": refused",
            "{\\\"url\\\":\\\"http://h?token=abc\\\"} | {\\\"url\\\":\\\"http://h?token=***\\\"}",
            "[http://h?token=abc]: (http://h?sig=abc), <http://h?sig=abc>. | [http://h?token=***]: (http://h?sig=***), <http://h?sig=***>.",
            "Failed: http://h?token=abc. | Failed: http://h?token=***.",
            "a http://u:p@h/x b https://h?page=1&PINCODE=1#top c | a http://h/x b https://h?page=1&PINCODE=***#top c",
            "http://u:p@w@h:8443, http://u:p'w@h | http://h:8443, http://h",
            "http://h/%zz?a={b}&access%5Ftoken=%zz^abc | http://h/%zz?a={b}&access%5Ftoken=***",
            "http://h?token=a'b)c?d,e&page=1 | http://h?token=***&page=1",
            "http://h?next=http://u:p@i?token=abc&page=1 | http://h?next=http://i?token=***&page=1",
            "http://h?token=http://i?page=1&page=2 | http://h?token=***&page=2",
            "jdbc:postgresql://u:p@db/app?password=$1 | jdbc:postgresql://db/app?password=***"
        }
    )
    @DisplayName("Should mask every URL in a text and keep the rest")
    void shouldMaskUrlsInText(final String text, final String expected) {
        // Given: A text with URLs that hold credentials

        // When: Masking the text
        final String masked = HttpUriMasker.maskText(text, passwordMasker);

        // Then: Only the credentials are gone
        assertThat(masked, is(equalTo(expected)));
    }

    @Test
    @DisplayName("Should mask URLs in every line of a stack trace")
    void shouldMaskUrlsInStackTrace() {
        // Given: A stack trace with URLs in the message of the exception and its cause
        final String trace =
            "a.B: I/O error on http://h?token=abc\r\n\tat app//a.B.c(B.java:1)\nCaused by: a.C: http://u:p@h\n\t... 2 more\n";

        // When: Masking the stack trace
        final String masked = HttpUriMasker.maskText(trace, passwordMasker);

        // Then: Lines and frames are kept
        assertThat(
            masked,
            is(equalTo("a.B: I/O error on http://h?token=***\r\n\tat app//a.B.c(B.java:1)\nCaused by: a.C: http://h\n\t... 2 more\n"))
        );
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
        strings = {
            "",
            "Mail jane@example.com, or call f(a?token=abc&password=def) // user:pw@host",
            "See https://example.com/a@b?page=1&sort=name#top, and ://",
            "\tat java.base/java.lang.Thread.run(Thread.java:1583)\n"
        }
    )
    @DisplayName("Should keep text without credentials in URLs identical")
    void shouldKeepTextWithoutUrlCredentials(final String text) {
        // Given / When / Then: Nothing changes
        assertThat(HttpUriMasker.maskText(text, passwordMasker), is(equalTo(text)));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "://",
            "a://a:a",
            "http://a?a=",
            "http://a?a&",
            "@",
            "?",
            "'"
        }
    )
    @DisplayName("Should mask long hostile text in linear time")
    void shouldMaskLongTextInLinearTime(final String part) {
        // Given: A long text that repeats a part of a URL without a separator
        final String text = "http://" + part.repeat(500_000);

        // When & Then: Masking it ends quickly
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> HttpUriMasker.maskText(text, passwordMasker));
    }

    @Test
    @DisplayName("Should return null when query is null")
    void shouldReturnNullWhenQueryIsNull() {
        // Given / When / Then: An absent query stays absent
        assertThat(HttpUriMasker.maskQuery(null, passwordMasker), is(nullValue()));
    }
}
