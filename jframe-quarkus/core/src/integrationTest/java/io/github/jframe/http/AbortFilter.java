package io.github.jframe.http;

import jakarta.annotation.Priority;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

/** Aborts requests carrying an {@code x-abort} header, halfway through the JFrame filters. */
@Provider
@Priority(350)
public class AbortFilter implements ContainerRequestFilter {

    @Override
    public void filter(final ContainerRequestContext requestContext) {
        if (requestContext.getHeaderString("x-abort") != null) {
            requestContext.abortWith(
                Response.status(Response.Status.FORBIDDEN).type(MediaType.TEXT_PLAIN).entity("aborted body").build()
            );
        }
    }
}
