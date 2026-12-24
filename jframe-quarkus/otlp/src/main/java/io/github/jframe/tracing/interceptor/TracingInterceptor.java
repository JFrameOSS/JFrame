package io.github.jframe.tracing.interceptor;

import io.github.jframe.autoconfigure.OpenTelemetryConfig;
import io.github.jframe.logging.ecs.EcsField;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import io.github.jframe.security.AuthenticationConstants;
import io.github.jframe.tracing.MethodExclusionRules;
import io.github.jframe.tracing.SpanExceptionRecorder;
import io.github.jframe.tracing.SpanNamingUtil;
import io.github.jframe.tracing.Traced;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;

import static io.github.jframe.logging.ecs.EcsFieldNames.*;

/**
 * Wraps {@link Traced} methods in OpenTelemetry spans.
 *
 * <p>Skipped when OTLP is disabled or {@link MethodExclusionRules} excludes the method.
 */
@Slf4j
@Interceptor
@Priority(Interceptor.Priority.LIBRARY_BEFORE)
@Traced
public class TracingInterceptor {

    /** Custom span name per method, empty when none. */
    private final ConcurrentHashMap<Method, String> spanNameCache = new ConcurrentHashMap<>();

    /** Lazily initialised; Mockito {@code @InjectMocks} injects a test double via reflection. */
    private volatile Tracer tracer;

    @Inject
    private OpenTelemetryConfig config;

    @Inject
    private PasswordMasker passwordMasker;

    private Tracer resolveTracer() {
        if (tracer == null) {
            tracer = GlobalOpenTelemetry.getTracer("jframe-otlp");
        }
        return tracer;
    }

    /**
     * Wraps the target method invocation in an OpenTelemetry span.
     *
     * @param context the CDI invocation context
     * @return the return value from the intercepted method
     * @throws Exception if the intercepted method throws
     */
    @AroundInvoke
    public Object aroundInvoke(final InvocationContext context) throws Exception {
        if (config.disabled()) {
            return context.proceed();
        }
        final String methodName = context.getMethod().getName();
        return isExcluded(methodName) ? context.proceed() : proceedInSpan(context, methodName);
    }

    @SuppressWarnings(
        {
            "try",
            "PMD.UnusedLocalVariable"
        }
    )
    private Object proceedInSpan(final InvocationContext context, final String methodName) throws Exception {
        final String className = SpanNamingUtil.resolveClassName(context.getTarget().getClass().getSimpleName());

        final String spanName = resolveSpanName(context, className, methodName);
        final Span span = resolveTracer()
            .spanBuilder(spanName)
            .setAttribute(SPAN_SERVICE_NAME.getKey(), className)
            .setAttribute(SPAN_SERVICE_METHOD.getKey(), methodName)
            .startSpan();

        // Ensure traceId/spanId are in MDC so log lines include them
        final String previousTraceId = EcsFields.get(TRACE_ID);
        final String previousSpanId = EcsFields.get(SPAN_ID);
        EcsFields.tag(TRACE_ID, span.getSpanContext().getTraceId());
        EcsFields.tag(SPAN_ID, span.getSpanContext().getSpanId());

        enrichSpanAndLog(span, spanName);

        final long startTime = System.nanoTime();
        try (Scope scope = span.makeCurrent()) {
            final Object result = context.proceed();
            log.trace("[OPENTELEMETRY] Completed {} in {}ms", spanName, elapsedMillis(startTime));
            return result;
        } catch (final Exception exception) {
            handleSpanError(span, spanName, startTime, exception);
            throw exception;
        } finally {
            span.end();
            restoreMdcField(TRACE_ID, previousTraceId);
            restoreMdcField(SPAN_ID, previousSpanId);
        }
    }

    private void enrichSpanAndLog(final Span span, final String spanName) {
        final String user = EcsFields.getOrDefault(USER_NAME, AuthenticationConstants.ANONYMOUS);
        final String txId = EcsFields.get(TX_ID);
        final String requestId = EcsFields.get(REQUEST_ID);

        span.setAttribute(SPAN_HTTP_REMOTE_USER.getKey(), user);
        setAttributeIfPresent(span, SPAN_HTTP_TRANSACTION_ID.getKey(), txId);
        setAttributeIfPresent(span, SPAN_HTTP_REQUEST_ID.getKey(), requestId);

        log.trace(
            "[OPENTELEMETRY] Entering {} | user={} traceId={} spanId={}",
            spanName,
            user,
            span.getSpanContext().getTraceId(),
            span.getSpanContext().getSpanId()
        );
    }

    private void handleSpanError(
        final Span span,
        final String spanName,
        final long startTime,
        final Exception exception) {

        final long durationMs = elapsedMillis(startTime);
        SpanExceptionRecorder.recordException(span, exception, passwordMasker);
        span.setStatus(StatusCode.ERROR);
        log.error(
            "[OPENTELEMETRY] Failed {} in {}ms | error={} message={}",
            spanName,
            durationMs,
            exception.getClass().getSimpleName(),
            exception.getMessage() != null ? HttpUriMasker.maskText(exception.getMessage(), passwordMasker) : ""
        );
    }

    private boolean isExcluded(final String methodName) {
        return MethodExclusionRules.isExcluded(methodName, config.excludedMethods());
    }

    private String resolveSpanName(final InvocationContext context, final String className, final String methodName) {
        final String customName = spanNameCache.computeIfAbsent(context.getMethod(), method -> {
            final Traced traced = method.getAnnotation(Traced.class);
            return traced == null ? "" : traced.value();
        });
        return SpanNamingUtil.resolveSpanName(className, methodName, customName);
    }

    private static long elapsedMillis(final long startTime) {
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    private void setAttributeIfPresent(final Span span, final String key, final String value) {
        if (value != null && !value.isBlank()) {
            span.setAttribute(key, value);
        }
    }

    private void restoreMdcField(final EcsField field, final String previousValue) {
        if (previousValue != null) {
            EcsFields.tag(field, previousValue);
        } else {
            EcsFields.clear(field);
        }
    }
}
