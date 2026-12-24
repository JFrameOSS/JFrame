package io.github.jframe.tracing;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Mono;

import java.util.Optional;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;

import static io.github.jframe.logging.HttpLogger.logRequest;
import static io.github.jframe.logging.ReactiveHttpLogger.logReactiveResponse;
import static io.github.jframe.logging.ecs.EcsFieldNames.*;
import static io.github.jframe.util.constants.Constants.Headers.*;

/**
 * A filter for logging and tracing {@code WebClient} calls, available when the application provides WebFlux.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnClass(name = "org.springframework.web.reactive.function.client.WebClient")
public class ReactiveHttpFilter {

    private final Optional<SpanManager> spanManager;
    private final PasswordMasker passwordMasker;

    @Value("${jframe.logging.response-length}")
    private int responseLength;

    /**
     * Returns an ExchangeFilterFunction that processes requests and responses for logging and tracing.
     *
     * @param serviceName the name of the service being called
     * @return an ExchangeFilterFunction for logging and tracing HTTP requests and responses
     */
    public ExchangeFilterFunction getExchangeFilter(final String serviceName) {
        log.debug("Creating exchange filter for service: '{}'", serviceName);
        return (request, next) -> {
            final ClientRequest enrichedRequest = enrichRequest(request, serviceName);
            final Span span = (Span) enrichedRequest.attributes().get(SPAN_TRACING_SPAN);
            return endSpanWithExchange(Mono.defer(() -> next.exchange(enrichedRequest)), span)
                .flatMap(response -> logReactiveResponse(response, responseLength, passwordMasker));
        };
    }

    private ClientRequest enrichRequest(final ClientRequest request, final String serviceName) {
        if (log.isTraceEnabled()) {
            log.trace("Processing Exchange Filter with MDC context: {}", MDC.getCopyOfContextMap());
        }
        final ClientRequest.Builder builder = ClientRequest.from(request);
        addHeaderIfPresent(builder, REQ_ID_HEADER, EcsFields.get(REQUEST_ID));
        addHeaderIfPresent(builder, TX_ID_HEADER, EcsFields.get(TX_ID));

        spanManager.ifPresent(sm -> {
            final Span span = sm.createOutboundSpan(request.method(), request.url(), serviceName);
            builder.attribute(SPAN_TRACING_SPAN, span);
            injectSpan(sm, span, builder);
        });

        final ClientRequest enrichedRequest = builder.build();
        logRequest(enrichedRequest.method(), enrichedRequest.url(), enrichedRequest.headers(), passwordMasker);
        return enrichedRequest;
    }

    @SuppressWarnings(
        {
            "try",
            "PMD.UnusedLocalVariable"
        }
    )
    private static void injectSpan(final SpanManager manager, final Span span, final ClientRequest.Builder builder) {
        try (Scope scope = span.makeCurrent()) {
            manager.injectTraceContext(builder, (carrier, name, value) -> carrier.headers(headers -> headers.set(name, value)));
        }
    }

    private Mono<ClientResponse> endSpanWithExchange(final Mono<ClientResponse> exchange, final Span span) {
        if (spanManager.isEmpty() || span == null) {
            return exchange;
        }
        final SpanManager manager = spanManager.get();
        return withCurrentSpan(exchange, span)
            .doOnNext(response -> manager.enrichOutboundSpan(span, response.statusCode(), response.headers().asHttpHeaders()))
            .doOnError(throwable -> {
                SpanExceptionRecorder.recordException(span, throwable, passwordMasker);
                span.setStatus(StatusCode.ERROR);
            })
            .doOnTerminate(() -> finishIfActive(manager, span))
            .doOnCancel(() -> finishIfActive(manager, span));
    }

    /** Makes the span current on the subscribing thread only, until the subscription returns. */
    @SuppressWarnings(
        {
            "try",
            "PMD.UnusedLocalVariable"
        }
    )
    private static Mono<ClientResponse> withCurrentSpan(final Mono<ClientResponse> exchange, final Span span) {
        return Mono.fromDirect(subscriber -> {
            try (Scope scope = span.makeCurrent()) {
                exchange.subscribe(subscriber);
            }
        });
    }

    /** A cancel signal can still arrive after the response has ended the span. */
    private static void finishIfActive(final SpanManager manager, final Span span) {
        if (span.isRecording()) {
            manager.finishSpan(span);
        }
    }

    private static void addHeaderIfPresent(final ClientRequest.Builder builder, final String name, final String value) {
        if (value != null && !value.isBlank()) {
            builder.header(name, value);
        }
    }
}
