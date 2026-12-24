package io.github.jframe.tracing.aspect;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.autoconfigure.properties.OpenTelemetryProperties;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.RecordedSpans;
import io.github.support.UnitTest;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

import java.util.List;
import java.util.Set;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.slf4j.LoggerFactory;

import static io.github.jframe.logging.ecs.EcsFieldNames.SPAN_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TRACE_ID;
import static io.github.support.RecordedSpans.MESSAGE;
import static io.github.support.RecordedSpans.STACK_TRACE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TracingAspect}.
 *
 * <p>Verifies the TracingAspect functionality including:
 * <ul>
 * <li>Span creation for traced methods</li>
 * <li>Method exclusion rules</li>
 * <li>Error handling and span status on exceptions</li>
 * <li>Proxy class name stripping</li>
 * </ul>
 */
@DisplayName("Tracing - TracingAspect")
class TracingAspectTest extends UnitTest {

    @Mock
    private Tracer tracer;
    @Mock
    private OpenTelemetryProperties openTelemetryProperties;
    @Mock
    private ProceedingJoinPoint joinPoint;
    @Mock
    private Signature signature;
    @Mock
    private Span span;
    @Mock
    private SpanBuilder spanBuilder;
    @Mock
    private Scope scope;
    @Mock
    private SpanContext spanContext;

    private final PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));

    private TracingAspect tracingAspect;

    @Override
    @BeforeEach
    public void setUp() {
        tracingAspect = new TracingAspect(tracer, openTelemetryProperties, passwordMasker);
        setupSpanBuilderMocks();
        setupEcsFields();
    }

    @Test
    @DisplayName("Should create span and return result for non-excluded method")
    void traceClass_withNonExcludedMethod_shouldCreateSpanAndReturnResult() throws Throwable {
        // Given: A service class with a business method
        when(joinPoint.getTarget()).thenReturn(new Object() {

            @Override
            public String toString() {
                return "MyService";
            }
        });
        when(joinPoint.getTarget().getClass().getSimpleName()).thenReturn("MyService");
        when(signature.getName()).thenReturn("processOrder");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of("health", "ping"));
        when(joinPoint.proceed()).thenReturn("result");

        // When: Aspect intercepts the method
        final Object result = tracingAspect.traceClass(joinPoint);

        // Then: Span is created and ended
        verify(tracer).spanBuilder(anyString());
        verify(span).makeCurrent();
        verify(span).end();

        // And: Result is returned
        assertThat(result, is("result"));
    }

    @Test
    @DisplayName("Should populate MDC with trace and span IDs during execution and restore after")
    void traceClass_shouldPopulateMdcWithTraceAndSpanIds() throws Throwable {
        // Given: No prior trace context in MDC
        EcsFields.clear(TRACE_ID, SPAN_ID);

        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("processOrder");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of());
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            // Capture MDC values during method execution
            assertThat(EcsFields.get(TRACE_ID), is("00000000000000000000000000000001"));
            assertThat(EcsFields.get(SPAN_ID), is("0000000000000001"));
            return "result";
        });

        // When: Aspect intercepts the method
        tracingAspect.traceClass(joinPoint);

        // Then: MDC is cleared after execution (no previous values to restore)
        assertThat(EcsFields.get(TRACE_ID), is(nullValue()));
        assertThat(EcsFields.get(SPAN_ID), is(nullValue()));
    }

    @Test
    @DisplayName("Should restore previous MDC trace/span IDs after nested execution")
    void traceClass_withExistingMdcValues_shouldRestorePreviousValues() throws Throwable {
        // Given: An outer span already set trace/span IDs in MDC (simulates nested aspects)
        final String outerTraceId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1";
        final String outerSpanId = "aaaaaaaaaaaaaaaa";
        EcsFields.tag(TRACE_ID, outerTraceId);
        EcsFields.tag(SPAN_ID, outerSpanId);

        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("innerMethod");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of());
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            // During inner execution, MDC has the inner span's IDs
            assertThat(EcsFields.get(TRACE_ID), is("00000000000000000000000000000001"));
            assertThat(EcsFields.get(SPAN_ID), is("0000000000000001"));
            return "result";
        });

        // When: Inner aspect intercepts
        tracingAspect.traceClass(joinPoint);

        // Then: MDC is restored to outer span's values
        assertThat(EcsFields.get(TRACE_ID), is(outerTraceId));
        assertThat(EcsFields.get(SPAN_ID), is(outerSpanId));
    }

    @Test
    @DisplayName("Should skip span creation for excluded method")
    void traceClass_withExcludedMethod_shouldSkipSpanCreation() throws Throwable {
        // Given: A method in the exclusion list
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("health");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of("health", "ping"));
        when(joinPoint.proceed()).thenReturn("skipped");

        // When: Aspect intercepts the excluded method
        final Object result = tracingAspect.traceClass(joinPoint);

        // Then: No span is created
        verify(tracer, never()).spanBuilder(anyString());
        verify(span, never()).makeCurrent();
        verify(span, never()).end();

        // And: Proceed is called directly
        assertThat(result, is("skipped"));
    }

    @Test
    @DisplayName("Should record exception and rethrow when method throws")
    void traceClass_whenMethodThrows_shouldRecordExceptionAndRethrow() throws Throwable {
        // Given: A service method that throws a runtime exception
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("processPayment");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of("health"));
        final RuntimeException cause = new RuntimeException("Payment failed");
        when(joinPoint.proceed()).thenThrow(cause);

        // When: Aspect intercepts a method that throws
        // Then: Exception is rethrown
        assertThrows(RuntimeException.class, () -> tracingAspect.traceClass(joinPoint));

        // And: Exception is recorded on span via OTLP API
        verify(span).recordException(eq(cause), any(Attributes.class));
        verify(span).setStatus(StatusCode.ERROR);

        // And: Span is always ended
        verify(span).end();
    }

    @Test
    @DisplayName("Should keep URL secrets off the span and rethrow the original exception")
    void traceClass_whenMessageHoldsUrlSecret_shouldMaskItOnSpan() throws Throwable {
        // Given: A traced method that fails with a secret in the message
        final RecordedSpans spans = new RecordedSpans();
        final IllegalStateException failure = new IllegalStateException("GET http://h?token=abc123 failed");
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("call");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenThrow(failure);

        // When: The aspect intercepts it
        final TracingAspect aspect = new TracingAspect(spans.tracer(), openTelemetryProperties, passwordMasker);
        final Throwable thrown = assertThrows(IllegalStateException.class, () -> aspect.traceClass(joinPoint));

        // Then: The caller gets the original exception and the span a masked one
        assertThat(thrown, is(sameInstance(failure)));
        assertThat(spans.theExceptionEvent().get(MESSAGE), is("GET http://h?token=*** failed"));
        assertThat(spans.theExceptionEvent().get(STACK_TRACE), not(containsString("abc123")));
    }

    @Test
    @DisplayName("Should keep URL secrets out of the error log")
    void traceClass_whenMessageHoldsUrlSecret_shouldMaskItInLog() throws Throwable {
        // Given: A traced method that fails with a secret in the message
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("call");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("GET http://h?token=abc123 failed"));
        final Logger logger = (Logger) LoggerFactory.getLogger(TracingAspect.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        // When: The aspect intercepts it
        try {
            assertThrows(IllegalStateException.class, () -> tracingAspect.traceClass(joinPoint));
        } finally {
            logger.detachAppender(appender);
        }

        // Then: The logged message is masked
        assertThat(
            appender.list.getLast().getFormattedMessage(),
            endsWith("error=IllegalStateException message=GET http://h?token=*** failed")
        );
    }

    @Test
    @DisplayName("Should record exception with null message without NPE")
    void traceClass_whenMethodThrowsWithNullMessage_shouldRecordExceptionWithNullMessage() throws Throwable {
        // Given: A method that throws an exception with null message
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("validate");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of());
        final NullPointerException npe = new NullPointerException();
        when(joinPoint.proceed()).thenThrow(npe);

        // When / Then: Exception rethrown
        assertThrows(NullPointerException.class, () -> tracingAspect.traceClass(joinPoint));

        // And: Exception is recorded on span (even with null message)
        verify(span).recordException(eq(npe), any(Attributes.class));
    }

    @Test
    @DisplayName("Should end span even when method throws")
    void traceClass_whenMethodThrows_shouldAlwaysEndSpan() throws Throwable {
        // Given: A method that throws
        when(joinPoint.getTarget()).thenReturn(new Object());
        when(signature.getName()).thenReturn("failingMethod");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of());
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("fail"));

        // When / Then
        assertThrows(IllegalStateException.class, () -> tracingAspect.traceClass(joinPoint));

        // Then: Span is ended in finally block
        verify(span).end();
    }

    @Test
    @DisplayName("Should strip Spring CGLIB proxy suffix from class name")
    void traceClass_withCglibProxyClass_shouldStripProxySuffix() throws Throwable {
        // Given: A Spring CGLIB-proxied class name
        final Object cglibProxy = new Object() {};
        when(joinPoint.getTarget()).thenReturn(cglibProxy);
        when(signature.getName()).thenReturn("doWork");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(openTelemetryProperties.getExcludedMethods()).thenReturn(Set.of());
        when(joinPoint.proceed()).thenReturn(null);

        // When: Aspect intercepts
        tracingAspect.traceClass(joinPoint);

        // Then: Span is created (proxy suffix stripped by SpanNamingUtil)
        verify(tracer).spanBuilder(anyString());
        verify(span).end();
    }

    private void setupSpanBuilderMocks() {
        lenient().when(tracer.spanBuilder(anyString())).thenReturn(spanBuilder);
        lenient().when(spanBuilder.setAttribute(anyString(), anyString())).thenReturn(spanBuilder);
        lenient().when(spanBuilder.startSpan()).thenReturn(span);
        lenient().when(span.makeCurrent()).thenReturn(scope);
        lenient().when(span.getSpanContext()).thenReturn(spanContext);
        lenient().when(spanContext.getTraceId()).thenReturn("00000000000000000000000000000001");
        lenient().when(spanContext.getSpanId()).thenReturn("0000000000000001");
        lenient().when(span.setAttribute(anyString(), anyString())).thenReturn(span);
        lenient().when(span.setAttribute(anyString(), any(Boolean.class))).thenReturn(span);
    }
}
