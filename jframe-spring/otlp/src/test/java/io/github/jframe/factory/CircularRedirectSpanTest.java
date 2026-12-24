package io.github.jframe.factory;

import io.github.jframe.autoconfigure.properties.ApplicationProperties;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.tracing.HttpFilter;
import io.github.jframe.tracing.SpanManager;
import io.github.support.RecordedSpans;
import io.github.support.UnitTest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.apache.hc.client5.http.ClientProtocolException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

import static io.github.support.RecordedSpans.MESSAGE;
import static io.github.support.RecordedSpans.STACK_TRACE;
import static io.github.support.RecordedSpans.TYPE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verifies the span of a real circular redirect, whose exception message holds the full URL.
 */
@DisplayName("Factory - Circular redirect span")
class CircularRedirectSpanTest extends UnitTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final RecordedSpans spans = new RecordedSpans();

    @Test
    @DisplayName("Should keep the token in the redirect URL off the span")
    void shouldMaskTokenOfCircularRedirect() throws IOException {
        // Given: A server that keeps redirecting to a URL with a token
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/loop";
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Location", url + "?token=abc123&page=1");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();

        // When: Calling it through a traced client
        final ResourceAccessException thrown;
        try {
            final RestClient client = aTracedClient();
            thrown = assertThrows(ResourceAccessException.class, () -> client.get().uri(url).retrieve().body(String.class));
        } finally {
            server.stop(0);
        }

        // Then: The caller gets the original exception, with the token
        assertThat(thrown.getCause(), is(instanceOf(ClientProtocolException.class)));
        assertThat(thrown.getCause().getMessage(), containsString("token=abc123"));

        // And: The span has the masked URL
        assertThat(spans.theExceptionEvent().get(TYPE), is(equalTo(ClientProtocolException.class.getName())));
        assertThat(spans.theExceptionEvent().get(MESSAGE), containsString(url + "?token=***&page=1"));
        assertThat(spans.theExceptionEvent().get(STACK_TRACE), not(containsString("abc123")));
    }

    private RestClient aTracedClient() {
        final PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));
        final ApplicationProperties properties = new ApplicationProperties();
        properties.setName("test-service");
        properties.setVersion("0.0.1");
        return new TracedRestClientFactory(
            new StaticListableBeanFactory().getBeanProvider(RestClient.Builder.class),
            new HttpFilter(Optional.of(new SpanManager(spans.tracer(), spans.openTelemetry(), passwordMasker)), passwordMasker),
            new HttpClientSSLFactory(),
            properties
        ).builder("partner", TIMEOUT, TIMEOUT).build();
    }
}
