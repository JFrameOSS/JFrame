package io.github.jframe.logging.filter.type;

import io.github.jframe.logging.filter.FilterConfig;
import io.github.jframe.logging.filter.JFrameFilter;
import io.github.jframe.logging.logger.RequestResponseLogger;
import io.github.jframe.logging.voter.FilterVoter;
import io.github.jframe.logging.wrapper.CachingRequestContext;
import io.github.jframe.logging.wrapper.CachingResponseContext;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

/**
 * JAX-RS filter that logs full request and response details including body capture and masking.
 *
 * <p>Uses {@link FilterVoter} to decide whether logging is enabled for a given request.
 * Delegates actual logging to {@link RequestResponseLogger}.
 */
@Provider
@ApplicationScoped
@Priority(400)
@RequiredArgsConstructor
public class RequestResponseLogFilter implements ContainerRequestFilter, ContainerResponseFilter, JFrameFilter {

    private final RequestResponseLogger requestResponseLogger;
    private final FilterVoter filterVoter;
    private final FilterConfig filterConfig;

    @Override
    public void filter(final ContainerRequestContext requestContext) throws IOException {
        if (!filterConfig.requestResponse().enabled()) {
            return;
        }
        if (requestResponseLogger.isDebugEnabled() && filterVoter.enabled(requestContext)) {
            final CachingRequestContext cachingRequest = new CachingRequestContext(requestContext);
            requestResponseLogger.logRequest(cachingRequest);
        }
    }

    @Override
    public void filter(final ContainerRequestContext requestContext,
        final ContainerResponseContext responseContext) throws IOException {
        if (!filterConfig.requestResponse().enabled()) {
            return;
        }
        if (requestResponseLogger.isDebugEnabled() && filterVoter.enabled(requestContext)) {
            final CachingResponseContext cachingResponse = new CachingResponseContext(responseContext);
            requestResponseLogger.logResponse(requestContext, cachingResponse);
        }
    }
}
