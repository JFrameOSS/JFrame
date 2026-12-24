package io.github.jframe.tracing;

import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.support.RecordedSpans;
import io.github.support.UnitTest;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static io.github.support.RecordedSpans.MESSAGE;
import static io.github.support.RecordedSpans.STACK_TRACE;
import static io.github.support.RecordedSpans.TYPE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/**
 * Unit tests for {@link SpanExceptionRecorder}, on spans exported by the real SDK.
 */
@DisplayName("Tracing - SpanExceptionRecorder")
class SpanExceptionRecorderTest extends UnitTest {

    private final RecordedSpans spans = new RecordedSpans();
    private final PasswordMasker passwordMasker = new PasswordMasker(List.of("pinCode"));

    @Test
    @DisplayName("Should export the exception with masked message and stack trace")
    void shouldExportMaskedException() {
        // Given: An exception and a cause with secrets in their URLs
        final Throwable cause = new IllegalArgumentException("Circular redirect to 'http://jane:hunter2@h/a?pinCode=1234'");
        final Throwable throwable = new IllegalStateException("GET http://h/a?token=abc123&page=1 failed", cause);
        final Span span = spans.tracer().spanBuilder("call").startSpan();

        // When: Recording it
        SpanExceptionRecorder.recordException(span, throwable, passwordMasker);
        span.end();

        // Then: The exported event has the original type and frames, without the secrets
        final Attributes event = spans.theExceptionEvent();
        assertThat(event.get(TYPE), is(equalTo("java.lang.IllegalStateException")));
        assertThat(event.get(MESSAGE), is(equalTo("GET http://h/a?token=***&page=1 failed")));
        assertThat(
            event.get(STACK_TRACE),
            allOf(
                containsString("java.lang.IllegalStateException: GET http://h/a?token=***&page=1 failed"),
                containsString("Caused by: java.lang.IllegalArgumentException: Circular redirect to 'http://h/a?pinCode=***'"),
                containsString("at " + getClass().getName() + ".shouldExportMaskedException"),
                not(containsString("abc123")),
                not(containsString("hunter2")),
                not(containsString("1234"))
            )
        );

        // And: The exception itself is unchanged
        assertThat(throwable.getMessage(), containsString("abc123"));
    }

    @Test
    @DisplayName("Should export an exception without a message")
    void shouldExportExceptionWithoutMessage() {
        // Given: An exception without a message
        final Span span = spans.tracer().spanBuilder("call").startSpan();

        // When: Recording it
        SpanExceptionRecorder.recordException(span, new IllegalStateException(), passwordMasker);
        span.end();

        // Then: Only type and stack trace are exported
        final Attributes event = spans.theExceptionEvent();
        assertThat(event.get(TYPE), is(equalTo("java.lang.IllegalStateException")));
        assertThat(event.get(MESSAGE), is(nullValue()));
        assertThat(event.get(STACK_TRACE), containsString("java.lang.IllegalStateException"));
    }
}
