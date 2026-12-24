package io.github.jframe.http;

import io.quarkus.test.QuarkusExtensionTest;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.BeforeEach;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

/** Starts the test application and sends it real HTTP requests. */
abstract class HttpTestSupport {

    private static final String PORT_KEY = "quarkus.http.test-port";

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    static QuarkusExtensionTest application() {
        return new QuarkusExtensionTest()
            .withApplicationRoot(
                jar -> jar.addClasses(
                    HttpTestSupport.class,
                    HttpResource.class,
                    HttpResource.Account.class,
                    ContextProbe.class,
                    AbortFilter.class,
                    AccountCache.class,
                    AccountWriter.class,
                    CacheResource.class
                )
            )
            .addBootstrapCustomizer(bootstrap -> bootstrap.setExistingModel(QuarkusTestModel.load()))
            .overrideConfigKey(PORT_KEY, String.valueOf(freePort()))
            .overrideConfigKey("quarkus.thread-pool.core-threads", "1")
            .overrideConfigKey("quarkus.thread-pool.max-threads", "1")
            .overrideConfigKey("quarkus.log.category.\"io.github.jframe\".level", "DEBUG");
    }

    @BeforeEach
    void resetProbe() {
        ContextProbe.LEFTOVERS.clear();
        ContextProbe.LOG_LINES.clear();
    }

    static HttpResponse<String> send(final String method, final String path, final String... headers) throws Exception {
        final int port = ConfigProvider.getConfig().getValue(PORT_KEY, Integer.class);
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
        if (headers.length > 0) {
            request.headers(headers);
        }
        return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    static void assertContextIsCleared() throws Exception {
        final Map<String, String> leftovers = ContextProbe.LEFTOVERS.poll(5, TimeUnit.SECONDS);
        assertThat("response ended", leftovers, is(notNullValue()));
        assertThat("logging context after the request", leftovers, is(Map.of()));
        assertThat("logging context on the worker thread", ContextProbe.workerContext(), is(Map.of()));
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
