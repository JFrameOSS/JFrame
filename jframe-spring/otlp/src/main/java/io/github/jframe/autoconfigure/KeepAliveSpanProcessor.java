package io.github.jframe.autoconfigure;

import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;

/** Does nothing; its presence stops the SDK from returning no-op tracers, which have no trace ids. */
final class KeepAliveSpanProcessor implements SpanProcessor {

    @Override
    public void onStart(final Context parentContext, final ReadWriteSpan span) {
        // Never called: isStartRequired is false
    }

    @Override
    public boolean isStartRequired() {
        return false;
    }

    @Override
    public void onEnd(final ReadableSpan span) {
        // Never called: isEndRequired is false
    }

    @Override
    public boolean isEndRequired() {
        return false;
    }
}
