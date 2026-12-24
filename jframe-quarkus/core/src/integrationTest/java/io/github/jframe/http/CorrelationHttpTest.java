package io.github.jframe.http;

import io.github.jframe.logging.filter.type.RequestDurationFilter;
import io.github.jframe.logging.logger.DefaultRequestResponseLogger;
import io.quarkus.test.QuarkusExtensionTest;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

@DisplayName("Quarkus HTTP - Correlation ids with all filters enabled")
class CorrelationHttpTest extends HttpTestSupport {

    @RegisterExtension
    static final QuarkusExtensionTest APPLICATION = application()
        .overrideConfigKey("jframe.logging.filters.transaction-id.enabled", "true")
        .overrideConfigKey("jframe.logging.filters.request-id.enabled", "true");

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(
        {
            "GET, /http/json, 200",
            "HEAD, /http/json, 200",
            "GET, /http/uni, 200",
            "GET, /http/blocking-uni, 200",
            "GET, /http/stream, 200",
            "GET, /http/file, 200",
            "POST, /http/empty, 204",
            "GET, /http/error, 404",
            "GET, /http/unmatched, 404",
            "GET, /http/writer-failure, 500"
        }
    )
    @DisplayName("Should return both ids and clear the context")
    void shouldReturnBothIdsAndClearTheContext(final String method, final String path, final int status) throws Exception {
        // Given: A client-supplied transaction id
        final String transactionId = UUID.randomUUID().toString();

        // When: The request is sent
        final HttpResponse<String> response = send(method, path, TX_ID_HEADER, transactionId);

        // Then: Both headers are returned once and nothing is left behind
        assertThat(response.statusCode(), is(status));
        assertThat("transaction id", response.headers().allValues(TX_ID_HEADER), is(List.of(transactionId)));
        assertThat("request ids", response.headers().allValues(REQ_ID_HEADER).size(), is(1));
        assertContextIsCleared();
    }

    @Test
    @DisplayName("Should return both ids when another filter aborts the request")
    void shouldReturnBothIdsWhenAnotherFilterAbortsTheRequest() throws Exception {
        // Given: A request the abort filter rejects
        final String transactionId = UUID.randomUUID().toString();

        // When: The request is sent
        final HttpResponse<String> response = send("GET", "/http/json", TX_ID_HEADER, transactionId, "x-abort", "true");

        // Then: Both headers are returned and nothing is left behind
        assertThat(response.statusCode(), is(403));
        assertThat("transaction id", response.headers().allValues(TX_ID_HEADER), is(List.of(transactionId)));
        assertThat("request ids", response.headers().allValues(REQ_ID_HEADER).size(), is(1));
        assertContextIsCleared();
    }

    @Test
    @DisplayName("Should clear the context after a Multi, which bypasses the response filters")
    void shouldClearTheContextAfterMulti() throws Exception {
        // When: A Multi is streamed
        final HttpResponse<String> response = send("GET", "/http/multi");

        // Then: The body is intact and nothing is left behind
        assertThat(response.body(), is("onetwo"));
        assertContextIsCleared();
    }

    @ParameterizedTest
    @CsvSource({"/http/json", "/http/uni", "/http/error"})
    @DisplayName("Should log the returned ids on request, response and duration lines")
    void shouldLogTheReturnedIds(final String path) throws Exception {
        // When: A request is handled
        final HttpResponse<String> response = send("GET", path);
        assertContextIsCleared();

        // Then: Every line of the three filters carries the ids the client received
        for (final String prefix : List.of("Invoked", "Request is", "Response '", "Response is")) {
            assertLinesCarryIds(DefaultRequestResponseLogger.class, prefix, response);
        }
        assertLinesCarryIds(RequestDurationFilter.class, "Duration", response);
    }

    private static void assertLinesCarryIds(final Class<?> logger, final String prefix, final HttpResponse<String> response) {
        final List<ContextProbe.LogLine> lines = ContextProbe.LOG_LINES.stream()
            .filter(line -> line.logger().equals(logger.getName()) && line.message().startsWith(prefix))
            .toList();
        assertThat(prefix, lines, is(not(empty())));
        assertThat(
            prefix,
            lines.stream().map(line -> line.mdc().get(TX_ID.getKey())).toList(),
            everyItem(is(response.headers().firstValue(TX_ID_HEADER).orElse("no header")))
        );
        assertThat(
            prefix,
            lines.stream().map(line -> line.mdc().get(REQUEST_ID.getKey())).toList(),
            everyItem(is(response.headers().firstValue(REQ_ID_HEADER).orElse("no header")))
        );
    }
}
