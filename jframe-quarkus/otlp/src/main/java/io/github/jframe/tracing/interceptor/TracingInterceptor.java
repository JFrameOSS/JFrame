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
 * CDI interceptor that wraps intercepted method invocations in OpenTelemetry spans.
 *
 * <p>Activated on methods or types annotated with {@link Traced}. The interceptor:
 * <ul>
 * <li>Skips tracing when {@link OpenTelemetryConfig#disabled()} is {@code true}</li>
 * <li>Skips tracing for methods with prefixes: {@code get}, {@code set}, {@code is}</li>
 * <li>Skips tracing for well-known methods: {@code toString}, {@code hashCode},
 * {@code equals}, {@code clone}</li>
 * <li>Skips tracing for methods in {@link OpenTelemetryConfig#excludedMethods()} (case-insensitive)</li>
 * <li>Creates a span named {@code ClassName.methodName}, or uses a custom name
 * from {@link Traced#value()} when non-empty</li>
 * <li>Sets {@code service.name} and {@code service.method} span attributes</li>
 * <li>Enriches every span with {@code http.remote_user} (always), {@code http.transaction_id}
 * and {@code http.request_id} (only when non-blank in MDC)</li>
 * <li>On exception: records the exception via {@code span.recordException()},
 * sets {@code StatusCode.ERROR}, then re-throws</li>
 * <li>Always ends the span and closes the scope in a {@code finally} block</li>
 * </ul>
 */
@Slf4j
@Interceptor
@Priority(Interceptor.Priority.LIBRARY_BEFORE)
@Traced
public class TracingInterceptor {

    /** Sentinel stored in {@link #spanNameCache} when {@link Traced#value()} is empty. */
    private static final String NO_CUSTOM_SPAN_NAME = "";

    /**
     * Cache of resolved span names keyed by the intercepted {@link Method}.
     *
     * <p>The key set is bounded by the number of distinct {@code @Traced} methods in the
     * application — a small, finite set — so a plain {@link ConcurrentHashMap} is safe.
     * The cached value is the resolved span-name string (never {@code null}, because
     * {@link ConcurrentHashMap} cannot store {@code null} values). A sentinel
     * {@link #NO_CUSTOM_SPAN_NAME} is stored when the {@link Traced} annotation carries no
     * custom value, so that the empty-string case is also cached.
     */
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
        final String className = resolveClassName(context.getTarget().getClass().getSimpleName());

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
            final long durationMs = (System.nanoTime() - startTime) / 1_000_000;
            log.trace("[OPENTELEMETRY] Completed {} in {}ms", spanName, durationMs);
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

        final long durationMs = (System.nanoTime() - startTime) / 1_000_000;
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

    private String resolveClassName(final String simpleClassName) {
        return SpanNamingUtil.resolveClassName(simpleClassName);
    }

    private String resolveSpanName(final InvocationContext context, final String className, final String methodName) {
        final String cached = spanNameCache.computeIfAbsent(context.getMethod(), method -> {
            final Traced traced = method.getAnnotation(Traced.class);
            return (traced != null && !traced.value().isEmpty()) ? traced.value() : NO_CUSTOM_SPAN_NAME;
        });
        final String customName = cached.isEmpty() ? null : cached;
        return SpanNamingUtil.resolveSpanName(className, methodName, customName);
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
