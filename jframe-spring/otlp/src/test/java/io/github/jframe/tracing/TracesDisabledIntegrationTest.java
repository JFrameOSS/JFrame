package io.github.jframe.tracing;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.exception.core.BadRequestException;
import io.github.jframe.tracing.aspect.TracingAspect;
import io.github.support.ProblemJson;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.TraceId;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TRACE_ID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

/** OTLP enabled but trace export off: trace and span ids stay valid. */
@DisplayName("Spring OTLP Integration - trace ids without trace export")
@SpringBootTest(
    classes = TracesDisabledIntegrationTest.TracesDisabledApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "jframe.otlp.disabled=false",
        "jframe.otlp.traces.enabled=false",
        "jframe.otlp.metrics.enabled=false",
        "jframe.otlp.logs.enabled=false"
    }
)
public class TracesDisabledIntegrationTest {

    private final Logger aspectLogger = (Logger) LoggerFactory.getLogger(TracingAspect.class);
    private final ListAppender<ILoggingEvent> appender = new MdcCapturingAppender();

    @LocalServerPort
    private int port;

    @BeforeEach
    void attachAppender() {
        appender.start();
        aspectLogger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        aspectLogger.detachAppender(appender);
    }

    @Test
    @DisplayName("Should keep traceId and spanId in error bodies")
    public void shouldKeepTraceIdsInErrorBodies() throws Exception {
        // Given: A running application without trace export

        // When: An endpoint fails
        final HttpResponse<String> response = callFailingEndpoint();
        final Map<String, Object> body = ProblemJson.parse(response.body());

        // Then: The body carries valid ids
        assertThat(response.statusCode(), is(400));
        assertThat(TraceId.isValid((String) body.get("traceId")), is(true));
        assertThat(SpanId.isValid((String) body.get("spanId")), is(true));
    }

    @Test
    @DisplayName("Should put valid trace and span ids in TracingAspect logs")
    public void shouldPutValidIdsInTracingAspectLogs() throws Exception {
        // Given: A running application without trace export

        // When: A traced method fails, which TracingAspect logs
        callFailingEndpoint();

        // Then: The log entry carries valid, non-zero ids
        final List<ILoggingEvent> events = List.copyOf(appender.list);
        assertThat(events, hasSize(1));
        final Map<String, String> mdc = events.getFirst().getMDCPropertyMap();
        assertThat(TraceId.isValid(mdc.get(TRACE_ID.getKey())), is(true));
        assertThat(SpanId.isValid(mdc.get(SPAN_ID.getKey())), is(true));
    }

    private HttpResponse<String> callFailingEndpoint() throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/untraced/bad-request")).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** Captures the MDC on the logging thread; logback otherwise reads it lazily. */
    private static final class MdcCapturingAppender extends ListAppender<ILoggingEvent> {

        @Override
        protected void append(final ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    }


    /** Minimal application with a failing endpoint and open security. */
    @SpringBootApplication
    @RestController
    static class TracesDisabledApplication {

        @GetMapping("/untraced/bad-request")
        public void badRequest() {
            throw new BadRequestException();
        }

        @Bean
        SecurityFilterChain permitAll(final HttpSecurity http) throws Exception {
            return http.csrf(csrf -> csrf.disable()).authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }
    }
}
