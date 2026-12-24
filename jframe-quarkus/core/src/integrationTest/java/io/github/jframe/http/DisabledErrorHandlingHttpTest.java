package io.github.jframe.http;

import io.quarkus.test.QuarkusExtensionTest;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

@DisplayName("Quarkus HTTP - Error handling disabled")
class DisabledErrorHandlingHttpTest extends HttpTestSupport {

    @RegisterExtension
    static final QuarkusExtensionTest APPLICATION = application()
        .overrideConfigKey("jframe.exception.enabled", "false");

    @ParameterizedTest
    @ValueSource(strings = {"/http/invalid-page", "/http/invalid-sort", "/http/invalid-search"})
    @DisplayName("Should leave the exception to Quarkus")
    void shouldLeaveTheExceptionToQuarkus(final String path) throws Exception {
        // When: The endpoint throws the exception
        final HttpResponse<String> response = send("GET", path);

        // Then: No JFrame body is rendered
        assertThat(response.statusCode(), is(500));
        assertThat(response.body(), not(containsString("errorCode")));
    }
}
