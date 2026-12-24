package io.github.jframe.autoconfigure;

import io.github.jframe.factory.TracedRestClientFactory;

import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.util.ClassUtils;

import com.sun.net.httpserver.HttpServer;

import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.REQUEST_PREFIX;
import static io.github.jframe.tracing.OpenTelemetryConstants.Logging.RESPONSE_PREFIX;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/** Runs an application in its own JVM, with the WebFlux and Reactor jars really missing from the classpath. */
@DisplayName("Integration Test - Application without WebFlux")
class ServletOnlyApplicationTest {

    /** The jars WebFlux brings in. OpenTelemetry's own WebFlux instrumentation stays, as it does for consumers. */
    private static final Pattern REACTIVE_JAR = Pattern.compile(
        "(spring-webflux|spring-boot-(starter-)?(webflux|reactor|netty|http-codec)|reactor-|reactive-streams|netty-).*\\.jar"
    );

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("Should start, trace and log RestClient calls when WebFlux is absent")
    void shouldStartAndTraceRestClientCallsWhenWebFluxIsAbsent() throws Exception {
        // Given: A local server
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 2);
                exchange.getResponseBody().write("ok".getBytes());
            }
        });
        server.start();

        try {
            // When: An application without WebFlux starts and calls it
            final Path log = tempDir.resolve("application.log");
            final int exitCode = runWithoutWebFlux("http://127.0.0.1:" + server.getAddress().getPort(), log);
            final String output = Files.readString(log);

            // Then: It ran without WebFlux, Reactor and the reactive filter
            assertThat(output, exitCode, is(0));
            assertThat(
                output,
                allOf(
                    containsString("webFlux=false"),
                    containsString("reactor=false"),
                    containsString("reactiveHttpFilter=false"),
                    containsString("body=ok")
                )
            );

            // And: The call is traced and logged
            assertThat(
                output,
                allOf(containsString("peer.service=orders"), containsString(REQUEST_PREFIX), containsString(RESPONSE_PREFIX))
            );
        } finally {
            server.stop(0);
        }
    }

    private static int runWithoutWebFlux(final String url, final Path log) throws Exception {
        final String classpath = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
            .filter(entry -> !REACTIVE_JAR.matcher(Path.of(entry).getFileName().toString()).matches())
            .collect(Collectors.joining(File.pathSeparator));
        final Process process = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp",
            classpath,
            ServletOnlyApplication.class.getName(),
            url
        ).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat("Application finished in time", process.waitFor(60, TimeUnit.SECONDS), is(true));
            return process.exitValue();
        } finally {
            process.destroyForcibly();
        }
    }

    /** Servlet application that makes one traced call and prints what it observed. */
    @EnableAutoConfiguration
    static class ServletOnlyApplication {

        /** Exits non-zero when startup or the call fails. */
        public static void main(final String[] args) {
            final SpringApplication application = new SpringApplication(ServletOnlyApplication.class);
            try (
                ConfigurableApplicationContext context = application.run(
                    "--server.port=0",
                    "--jframe.otlp.disabled=false",
                    "--otel.traces.exporter=logging",
                    "--otel.metrics.exporter=none",
                    "--otel.logs.exporter=none",
                    "--logging.level.io.github.jframe.logging.HttpLogger=DEBUG"
                )
            ) {
                final Duration timeout = Duration.ofSeconds(5);
                final String body = context.getBean(TracedRestClientFactory.class)
                    .builder("orders", timeout, timeout)
                    .build()
                    .get()
                    .uri(args[0])
                    .retrieve()
                    .body(String.class);

                print("webFlux", ClassUtils.isPresent("org.springframework.web.reactive.function.client.WebClient", null));
                print("reactor", ClassUtils.isPresent("reactor.core.publisher.Mono", null));
                print("reactiveHttpFilter", hasBeanOfType(context, "io.github.jframe.tracing.ReactiveHttpFilter"));
                print("body", body);
            }
        }

        private static boolean hasBeanOfType(final ConfigurableApplicationContext context, final String className) {
            return Arrays.stream(context.getBeanDefinitionNames())
                .map(context::getType)
                .anyMatch(type -> type != null && className.equals(type.getName()));
        }

        private static void print(final String name, final Object value) {
            System.out.println(name + "=" + value);
        }
    }
}
