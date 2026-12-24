package io.github.jframe.http;

import io.github.jframe.logging.model.RequestId;
import io.github.jframe.logging.model.TransactionId;
import io.quarkus.runtime.ExecutorRecorder;
import io.vertx.ext.web.Router;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import org.jboss.logmanager.ExtLogRecord;
import org.slf4j.MDC;

/** Records the logging context of every JFrame log line, and what is left of it once a response has ended. */
@ApplicationScoped
public class ContextProbe {

    /** One entry per ended response: the remaining MDC fields and ids. */
    static final BlockingQueue<Map<String, String>> LEFTOVERS = new LinkedBlockingQueue<>();

    static final List<LogLine> LOG_LINES = new CopyOnWriteArrayList<>();

    /** A log line with the MDC it was written with. */
    record LogLine(String logger, String message, Map<String, String> mdc) {
    }

    /** End handlers run in reverse order, so registering first means recording last. */
    void register(@Observes final Router router) {
        router.route("/http/*").order(-20_000).handler(context -> {
            context.addEndHandler(result -> LEFTOVERS.add(currentContext()));
            context.next();
        });
        Logger.getLogger("io.github.jframe").addHandler(new RecordingHandler());
    }

    /** Reads what is left on the single worker thread, after its current task. */
    static Map<String, String> workerContext() throws Exception {
        final CompletableFuture<Map<String, String>> found = new CompletableFuture<>();
        ExecutorRecorder.getCurrent().execute(() -> found.complete(currentContext()));
        return found.get(5, TimeUnit.SECONDS);
    }

    private static Map<String, String> currentContext() {
        final Map<String, String> found = new TreeMap<>();
        final Map<String, String> mdc = MDC.getCopyOfContextMap();
        if (mdc != null) {
            found.putAll(mdc);
        }
        if (TransactionId.get() != null) {
            found.put("TransactionId", TransactionId.get());
        }
        if (RequestId.get() != null) {
            found.put("RequestId", RequestId.get());
        }
        return found;
    }

    private static final class RecordingHandler extends Handler {

        @Override
        public void publish(final LogRecord logRecord) {
            final ExtLogRecord line = ExtLogRecord.wrap(logRecord);
            LOG_LINES.add(new LogLine(line.getLoggerName(), new SimpleFormatter().formatMessage(line), line.getMdcCopy()));
        }

        @Override
        public void flush() {
            // Nothing is buffered
        }

        @Override
        public void close() {
            // Nothing to release
        }
    }
}
