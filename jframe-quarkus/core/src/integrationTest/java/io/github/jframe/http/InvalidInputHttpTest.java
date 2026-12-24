package io.github.jframe.http;

import io.quarkus.test.QuarkusExtensionTest;

import java.net.http.HttpResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

@DisplayName("Quarkus HTTP - Invalid page, sort and search input")
class InvalidInputHttpTest extends HttpTestSupport {

    @RegisterExtension
    static final QuarkusExtensionTest APPLICATION = application();

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        {
            "/http/invalid-page, INVALID_PAGE, Invalid page number or size",
            "/http/invalid-sort, INVALID_SORT, Invalid sort field or direction",
            "/http/invalid-search, INVALID_SEARCH, Invalid search field or value"
        }
    )
    @DisplayName("Should render a 400 Problem Details response")
    void shouldRenderProblemDetails(final String path, final String errorCode, final String detail) throws Exception {
        // When: The endpoint throws the exception
        final HttpResponse<String> response = send("GET", path);

        // Then: The response is a Problem Details body
        final JsonNode body = new ObjectMapper().readTree(response.body());
        assertThat(response.statusCode(), is(400));
        assertThat(response.headers().firstValue("content-type").orElse(null), is("application/problem+json"));
        assertThat(body.path("title").asText(), is("Bad Request"));
        assertThat(body.path("status").asInt(), is(400));
        assertThat(body.path("detail").asText(), is(detail));
        assertThat(body.path("errorCode").asText(), is(errorCode));
    }
}
