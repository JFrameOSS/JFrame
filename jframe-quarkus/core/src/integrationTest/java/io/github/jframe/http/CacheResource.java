package io.github.jframe.http;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Stores one account per request, through a second bean that shares the cache. */
@Path("/cache")
public class CacheResource {

    @Inject
    AccountCache cache;

    @Inject
    AccountWriter writer;

    /** Returns the cache size before and after the write. */
    @GET
    @Path("/{name}")
    @Produces(MediaType.TEXT_PLAIN)
    public String store(@PathParam("name") final String name) {
        final int before = cache.size();
        writer.write(name);
        return before + "," + cache.size() + "," + cache.contains(name);
    }
}
