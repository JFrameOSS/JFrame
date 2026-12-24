package io.github.jframe.http;

import io.quarkus.test.QuarkusExtensionTest;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

@DisplayName("Quarkus HTTP - Only the transaction id filter enabled")
class DisabledFiltersHttpTest extends HttpTestSupport {

    @RegisterExtension
    static final QuarkusExtensionTest APPLICATION = application()
        .overrideConfigKey("jframe.logging.filters.transaction-id.enabled", "true")
        .overrideConfigKey("jframe.logging.filters.request-duration.enabled", "false")
        .overrideConfigKey("jframe.logging.filters.request-response.enabled", "false");

    @ParameterizedTest
    @ValueSource(strings = {"/http/json", "/http/error", "/http/multi"})
    @DisplayName("Should clear the context and omit the disabled request id")
    void shouldClearTheContext(final String path) throws Exception {
        // When: A request is handled without the logging filters
        final HttpResponse<String> response = send("GET", path);

        // Then: Nothing is left behind and only the enabled id may be returned
        assertThat(response.headers().firstValue(REQ_ID_HEADER).isPresent(), is(false));
        assertThat(response.headers().firstValue(TX_ID_HEADER).isPresent(), is(!path.endsWith("multi")));
        assertContextIsCleared();
    }
}
