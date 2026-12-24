package io.github.jframe.tracing;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.opentelemetry.api.trace.Span;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Mono;

import java.util.Optional;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;

import static io.github.jframe.logging.HttpLogger.logRequest;
import static io.github.jframe.logging.ReactiveHttpLogger.logReactiveResponse;
import static io.github.jframe.logging.ecs.EcsFieldNames.*;
import static io.github.jframe.util.constants.Constants.Headers.*;
import static java.util.Objects.nonNull;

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
        return ExchangeFilterFunction
            .ofRequestProcessor(request -> processRequest(request, serviceName))
            .andThen(ExchangeFilterFunction.ofResponseProcessor(this::processResponse));
    }

    private Mono<ClientRequest> processRequest(final ClientRequest request, final String serviceName) {
        if (log.isTraceEnabled()) {
            log.trace("Processing Exchange Filter with MDC context: {}", MDC.getCopyOfContextMap());
        }
        final ClientRequest.Builder builder = ClientRequest.from(request);
        addHeaderIfPresent(builder, REQ_ID_HEADER, EcsFields.get(REQUEST_ID));
        addHeaderIfPresent(builder, TX_ID_HEADER, EcsFields.get(TX_ID));

        spanManager.ifPresent(sm -> sm.injectTraceContext(builder, ClientRequest.Builder::header));
        spanManager.ifPresent(sm -> {
            final Span span = sm.createOutboundSpan(request.method(), request.url(), serviceName);
            builder.attribute(SPAN_TRACING_SPAN, span);
        });

        final ClientRequest enrichedRequest = builder.build();
        logRequest(enrichedRequest.method(), enrichedRequest.url(), enrichedRequest.headers(), passwordMasker);
        return Mono.just(enrichedRequest);
    }

    private Mono<ClientResponse> processResponse(final ClientResponse response) {
        final HttpRequest request = response.request();
        tagEcsFields(request.getHeaders());
        spanManager.ifPresent(sm -> {
            final Span span = (Span) request.getAttributes().get(SPAN_TRACING_SPAN);
            if (nonNull(span)) {
                try {
                    sm.enrichOutboundSpan(span, response.statusCode(), response.headers().asHttpHeaders());
                } finally {
                    sm.finishSpan(span);
                }
            }
        });

        return logReactiveResponse(response, responseLength, passwordMasker);
    }

    private void tagEcsFields(final HttpHeaders headers) {
        EcsFields.tag(TX_ID, headers.getFirst(TX_ID_HEADER));
        EcsFields.tag(REQUEST_ID, headers.getFirst(REQ_ID_HEADER));
    }

    private static void addHeaderIfPresent(final ClientRequest.Builder builder, final String name, final String value) {
        if (value != null && !value.isBlank()) {
            builder.header(name, value);
        }
    }
}
