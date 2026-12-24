package io.github.jframe.logging.logger;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.UnitTest;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.jframe.util.constants.Constants.Characters.SYSTEM_NEW_LINE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

/**
 * Unit tests for {@link HttpRequestResponseHeadersLogger}.
 */
@DisplayName("Unit Test - Spring HttpRequestResponseHeadersLogger")
public class HttpRequestResponseHeadersLoggerTest extends UnitTest {

    private HttpRequestResponseHeadersLogger headersLogger;

    @BeforeEach
    @Override
    public void setUp() {
        headersLogger = new HttpRequestResponseHeadersLogger(new PasswordMasker(List.of("password", "secret")));
    }

    @Test
    @DisplayName("Should mask sensitive headers of servlet request")
    public void shouldMaskSensitiveHeadersOfServletRequest() {
        // Given: A servlet request with credential, configured and ordinary headers
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Shared-Secret", "abc");
        request.addHeader("X-Info", "user=admin&password=hunter2");
        request.addHeader("Cookie", "SESSION=abc");
        request.addHeader("Authorization", "Bearer abc");
        request.addHeader("Accept", "application/json");
        request.addHeader("Accept", "text/plain");

        // When: Extracting the headers
        final String result = headersLogger.getTxRequestHeaders(request);

        // Then: Only the sensitive values are masked
        assertThat(
            result,
            is(
                equalTo(
                    lines(
                        "Accept: application/json, text/plain",
                        "Authorization: ***",
                        "Cookie: ***",
                        "X-Info: user=admin&password=***",
                        "X-Shared-Secret: ***"
                    )
                )
            )
        );
    }

    @Test
    @DisplayName("Should mask sensitive headers of servlet response")
    public void shouldMaskSensitiveHeadersOfServletResponse() {
        // Given: A servlet response with credential, configured and ordinary headers
        final MockHttpServletResponse response = new MockHttpServletResponse();
        response.addHeader("X-Shared-Secret", "abc");
        response.addHeader("X-Info", "user=admin&password=hunter2");
        response.addHeader("Set-Cookie", "SESSION=abc; HttpOnly");
        response.addHeader("Set-Cookie", "REMEMBER=def");
        response.addHeader("Authorization", "Bearer abc");
        response.addHeader("Cache-Control", "no-cache");

        // When: Extracting the headers
        final String result = headersLogger.getTxResponseHeaders(response);

        // Then: Only the sensitive values are masked
        assertThat(result, is(equalTo(maskedResponseHeaders())));
    }

    @Test
    @DisplayName("Should mask sensitive headers of outbound request")
    public void shouldMaskSensitiveHeadersOfOutboundRequest() {
        // Given: An outbound request with credential, configured and ordinary headers
        final MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, URI.create("https://example.com"));
        final HttpHeaders headers = request.getHeaders();
        headers.add("X-Shared-Secret", "abc");
        headers.add("X-Info", "user=admin&password=hunter2");
        headers.add("X-Api-Key", "abc");
        headers.add("Cookie", "SESSION=abc");
        headers.add("Authorization", "Bearer abc");
        headers.add("Accept", "application/json");

        // When: Extracting the headers
        final String result = headersLogger.getCallRequestHeaders(request);

        // Then: Only the sensitive values are masked
        assertThat(
            result,
            is(
                equalTo(
                    lines(
                        "Accept: application/json",
                        "Authorization: ***",
                        "Cookie: ***",
                        "X-Api-Key: ***",
                        "X-Info: user=admin&password=***",
                        "X-Shared-Secret: ***"
                    )
                )
            )
        );
    }

    @Test
    @DisplayName("Should mask sensitive headers of outbound response")
    public void shouldMaskSensitiveHeadersOfOutboundResponse() {
        // Given: An outbound response with credential, configured and ordinary headers
        final MockClientHttpResponse response = new MockClientHttpResponse(new byte[0], HttpStatus.OK);
        final HttpHeaders headers = response.getHeaders();
        headers.add("X-Shared-Secret", "abc");
        headers.add("X-Info", "user=admin&password=hunter2");
        headers.add("Set-Cookie", "SESSION=abc; HttpOnly");
        headers.add("Set-Cookie", "REMEMBER=def");
        headers.add("Authorization", "Bearer abc");
        headers.add("Cache-Control", "no-cache");

        // When: Extracting the headers
        final String result = headersLogger.getCallResponseHeaders(response);

        // Then: Only the sensitive values are masked
        assertThat(result, is(equalTo(maskedResponseHeaders())));
    }

    private static String maskedResponseHeaders() {
        return lines(
            "Authorization: ***",
            "Cache-Control: no-cache",
            "Set-Cookie: ***",
            "X-Info: user=admin&password=***",
            "X-Shared-Secret: ***"
        );
    }

    private static String lines(final String... lines) {
        return String.join(SYSTEM_NEW_LINE, lines) + SYSTEM_NEW_LINE;
    }
}
