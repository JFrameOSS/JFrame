package io.github.jframe.logging.filter.type;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.filter.JFrameFilter;
import io.github.jframe.logging.model.RequestId;
import io.github.jframe.logging.model.TransactionId;
import io.quarkus.vertx.http.runtime.filters.Filters;

import java.util.Objects;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;

/**
 * Clears the correlation ids and MDC fields, whichever other filters are enabled.
 *
 * <p>Response filters run in descending priority, so this one runs after all other JFrame filters.
 * Ids on a worker thread the request has left stay there until that thread handles another request.
 */
@Provider
@ApplicationScoped
@Priority(0)
public class LoggingContextCleanupFilter implements ContainerResponseFilter, JFrameFilter {

    private static final int ROUTE_PRIORITY = 1_000;

    /** Covers responses that bypass JAX-RS response filters, such as a streamed {@code Multi}. */
    void register(@Observes final Filters filters) {
        filters.register(context -> {
            context.addEndHandler(result -> clearEndedRequest());
            context.next();
        }, ROUTE_PRIORITY);
    }

    @Override
    public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        TransactionId.remove();
        RequestId.remove();
        EcsFields.clear();
    }

    /** Leaves ids of other requests on the same event loop thread alone; the MDC is bound to the request. */
    static void clearEndedRequest() {
        if (Objects.equals(TransactionId.get(), EcsFields.get(TX_ID))) {
            TransactionId.remove();
        }
        if (Objects.equals(RequestId.get(), EcsFields.get(REQUEST_ID))) {
            RequestId.remove();
        }
        EcsFields.clear();
    }
}
