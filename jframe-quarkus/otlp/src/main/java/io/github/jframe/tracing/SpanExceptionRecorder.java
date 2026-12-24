package io.github.jframe.tracing;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Records exceptions on spans without the credentials of URLs in their message and stack trace.
 */
public final class SpanExceptionRecorder {

    private static final AttributeKey<String> EXCEPTION_MESSAGE = AttributeKey.stringKey("exception.message");
    private static final AttributeKey<String> EXCEPTION_STACK_TRACE = AttributeKey.stringKey("exception.stacktrace");

    private SpanExceptionRecorder() {
        // Utility class, no instantiation
    }

    /**
     * Records an exception with a masked message and stack trace. The exception itself is not changed.
     *
     * @param span           the span to record on
     * @param throwable      the exception
     * @param passwordMasker the masker holding the configured fields to mask
     */
    public static void recordException(final Span span, final Throwable throwable, final PasswordMasker passwordMasker) {
        final StringWriter stackTrace = new StringWriter();
        throwable.printStackTrace(new PrintWriter(stackTrace, true));
        span.recordException(
            throwable,
            Attributes.builder()
                .put(EXCEPTION_MESSAGE, HttpUriMasker.maskText(throwable.getMessage(), passwordMasker))
                .put(EXCEPTION_STACK_TRACE, HttpUriMasker.maskText(stackTrace.toString(), passwordMasker))
                .build()
        );
    }
}
