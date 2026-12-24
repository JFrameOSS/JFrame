package io.github.jframe.logging.filter.type;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.autoconfigure.properties.LoggingProperties;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.logger.DefaultRequestResponseLogger;
import io.github.jframe.logging.logger.HttpRequestResponseBodyLogger;
import io.github.jframe.logging.logger.HttpRequestResponseDebugLogger;
import io.github.jframe.logging.logger.HttpRequestResponseHeadersLogger;
import io.github.jframe.logging.logger.RequestResponseLogger;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.voter.FilterVoter;
import io.github.jframe.logging.voter.MediaTypeVoter;
import io.github.jframe.logging.wrapper.ResettableHttpServletRequest;
import io.github.support.UnitTest;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.async.AsyncWebRequest;
import org.springframework.web.context.request.async.WebAsyncUtils;

import static io.github.jframe.logging.ecs.EcsFieldNames.HTTP_STATUS;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_DURATION;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_REQUEST_URI;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_STATUS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the logging context lifecycle across the JFrame filters, chained in their default order.
 */
@DisplayName("Logging Filters - MDC lifecycle across the filter chain")
public class LoggingFilterChainMdcTest extends UnitTest {

    private final Logger responseLogger = (Logger) LoggerFactory.getLogger(DefaultRequestResponseLogger.class);

    private final Logger durationLogger = (Logger) LoggerFactory.getLogger(RequestDurationFilter.class);

    private final ListAppender<ILoggingEvent> appender = new MdcCapturingAppender();

    private final FilterVoter filterVoter = mock(FilterVoter.class);

    private Level originalResponseLevel;

    private Level originalDurationLevel;

    private Filter[] filters;

    @BeforeEach
    @Override
    public void setUp() {
        MDC.clear();
        when(filterVoter.enabled(any(HttpServletRequest.class))).thenReturn(true);

        final PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));
        final LoggingProperties loggingProperties = new LoggingProperties();
        final DefaultRequestResponseLogger logger = new DefaultRequestResponseLogger(
            new HttpRequestResponseHeadersLogger(passwordMasker),
            new HttpRequestResponseBodyLogger(passwordMasker, loggingProperties),
            new HttpRequestResponseDebugLogger(),
            new MediaTypeVoter(List.of(), true),
            new MediaTypeVoter(List.of(), false),
            passwordMasker
        );
        filters = new Filter[] {
            new RequestIdFilter("X-Request-Id"),
            new TransactionIdFilter("X-Transaction-Id"),
            new RequestResponseLogFilter(logger, filterVoter, loggingProperties),
            new RequestDurationFilter(filterVoter)
        };

        originalResponseLevel = responseLogger.getLevel();
        originalDurationLevel = durationLogger.getLevel();
        responseLogger.setLevel(Level.DEBUG);
        durationLogger.setLevel(Level.DEBUG);
        appender.start();
        responseLogger.addAppender(appender);
        durationLogger.addAppender(appender);
    }

    @AfterEach
    public void tearDown() {
        responseLogger.detachAppender(appender);
        durationLogger.detachAppender(appender);
        responseLogger.setLevel(originalResponseLevel);
        durationLogger.setLevel(originalDurationLevel);
        MDC.clear();
    }

    @Test
    @DisplayName("Should leave no logging context behind for the next request on the same thread")
    public void shouldLeaveNoLoggingContextBehindForTheNextRequest() throws Exception {
        // Given: A first request that ended with status 201
        handle(new MockHttpServletRequest("GET", "/first"), new CapturingServlet(201), filters);
        final Map<String, String> contextBetweenRequests = currentContext();
        appender.list.clear();

        // When: A second request with another status is handled on the same thread
        handle(new MockHttpServletRequest("GET", "/second"), new CapturingServlet(404), filters);

        // Then: Nothing of the first request is left, and the second reports its own status
        assertThat(contextBetweenRequests, is(anEmptyMap()));
        final Map<String, String> responseLine = contextOfLineStartingWith("Response '/second'");
        assertThat(responseLine.get(HTTP_STATUS.getKey()), is("404"));
        assertThat(responseLine.get(TX_STATUS.getKey()), is("404 NOT_FOUND"));
    }

    @Test
    @DisplayName("Should keep request values available until the request has been logged")
    public void shouldKeepRequestValuesAvailableUntilTheRequestHasBeenLogged() throws Exception {
        // Given: A servlet that records the logging context
        final CapturingServlet servlet = new CapturingServlet(200);

        // When: The request is handled
        handle(new MockHttpServletRequest("GET", "/orders"), servlet, filters);

        // Then: The URI is on every later line, and the response line also has status and duration
        assertThat(servlet.context.get(TX_REQUEST_URI.getKey()), is("/orders"));
        assertThat(contextOfLineStartingWith("Duration").get(TX_REQUEST_URI.getKey()), is("/orders"));
        final Map<String, String> responseLine = contextOfLineStartingWith("Response '/orders'");
        assertThat(responseLine.get(TX_REQUEST_URI.getKey()), is("/orders"));
        assertThat(responseLine.get(HTTP_STATUS.getKey()), is("200"));
        assertThat(responseLine.get(TX_DURATION.getKey()), is(notNullValue()));
    }

    @Test
    @DisplayName("Should leave no logging context behind when the request fails")
    public void shouldLeaveNoLoggingContextBehindWhenTheRequestFails() {
        // Given: A servlet that throws
        final HttpServlet servlet = new HttpServlet() {

            @Override
            protected void service(final HttpServletRequest request, final HttpServletResponse response) {
                throw new IllegalStateException("boom");
            }
        };

        // When: The request is handled
        assertThrows(IllegalStateException.class, () -> handle(new MockHttpServletRequest("GET", "/orders"), servlet, filters));

        // Then: The logging context is empty
        assertThat(currentContext(), is(anEmptyMap()));
    }

    @Test
    @DisplayName("Should leave no logging context behind when logging the request fails")
    public void shouldLeaveNoLoggingContextBehindWhenLoggingTheRequestFails() throws Exception {
        // Given: A logger that fails after tagging the URI
        final RequestResponseLogger failingLogger = mock(RequestResponseLogger.class);
        when(failingLogger.isDebugEnabled()).thenReturn(true);
        doAnswer(invocation -> {
            EcsFields.tag(TX_REQUEST_URI, "/orders");
            throw new IOException("unreadable body");
        }).when(failingLogger).logRequest(any(ResettableHttpServletRequest.class));
        final Filter filter = new RequestResponseLogFilter(failingLogger, filterVoter, new LoggingProperties());

        // When: The request is handled
        assertThrows(
            IOException.class,
            () -> handle(new MockHttpServletRequest("GET", "/orders"), new CapturingServlet(200), filter)
        );

        // Then: The logging context is empty
        assertThat(currentContext(), is(anEmptyMap()));
    }

    @Test
    @DisplayName("Should clean up both the initial and the async dispatch")
    public void shouldCleanUpBothTheInitialAndTheAsyncDispatch() throws Exception {
        // Given: A request that starts async processing
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/async");
        final AsyncWebRequest asyncWebRequest = mock(AsyncWebRequest.class);
        when(asyncWebRequest.isAsyncStarted()).thenReturn(true);
        WebAsyncUtils.getAsyncManager(request).setAsyncWebRequest(asyncWebRequest);

        // When: The initial dispatch returns its thread to the pool
        handle(request, new CapturingServlet(200), filters);
        final Map<String, String> contextAfterInitialDispatch = currentContext();

        // And: The async dispatch completes the request
        when(asyncWebRequest.isAsyncStarted()).thenReturn(false);
        request.setDispatcherType(DispatcherType.ASYNC);
        final CapturingServlet asyncServlet = new CapturingServlet(200);
        handle(request, asyncServlet, filters);

        // Then: Neither thread keeps values, and the async dispatch still had the URI
        assertThat(contextAfterInitialDispatch, is(anEmptyMap()));
        assertThat(asyncServlet.context.get(TX_REQUEST_URI.getKey()), is("/async"));
        assertThat(contextOfLineStartingWith("Duration").get(TX_REQUEST_URI.getKey()), is("/async"));
        assertThat(currentContext(), is(anEmptyMap()));
    }

    @Test
    @DisplayName("Should clear the duration when request logging is not active")
    public void shouldClearTheDurationWhenRequestLoggingIsNotActive() throws Exception {
        // Given: Request and response logging is off
        responseLogger.setLevel(Level.INFO);

        // When: The request is handled
        handle(new MockHttpServletRequest("GET", "/orders"), new CapturingServlet(200), filters);

        // Then: The duration was logged and is gone afterwards
        assertThat(contextOfLineStartingWith("Duration").get(TX_DURATION.getKey()), is(notNullValue()));
        assertThat(currentContext(), is(anEmptyMap()));
    }

    private static void handle(final MockHttpServletRequest request, final HttpServlet servlet, final Filter... filters)
        throws Exception {
        new MockFilterChain(servlet, filters).doFilter(request, new MockHttpServletResponse());
    }

    private static Map<String, String> currentContext() {
        final Map<String, String> context = MDC.getCopyOfContextMap();
        return context == null ? Map.of() : context;
    }

    private Map<String, String> contextOfLineStartingWith(final String prefix) {
        return appender.list.stream()
            .filter(event -> event.getFormattedMessage().startsWith(prefix))
            .findFirst()
            .orElseThrow()
            .getMDCPropertyMap();
    }

    /** Responds with a fixed status and records the logging context. */
    private static final class CapturingServlet extends HttpServlet {

        private final int status;

        private final transient Map<String, String> context = new HashMap<>();

        private CapturingServlet(final int status) {
            this.status = status;
        }

        @Override
        protected void service(final HttpServletRequest request, final HttpServletResponse response) throws IOException {
            context.putAll(currentContext());
            response.setStatus(status);
            response.setContentType("text/plain");
            response.getWriter().write("body");
            response.getWriter().flush();
        }
    }


    /** Captures the MDC while logging, because the filters clear it afterwards. */
    private static final class MdcCapturingAppender extends ListAppender<ILoggingEvent> {

        @Override
        protected void append(final ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    }
}
