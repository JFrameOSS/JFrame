package io.github.jframe.http;

import io.github.jframe.exception.page.InvalidPageException;
import io.github.jframe.exception.search.InvalidSearchException;
import io.github.jframe.exception.sort.InvalidSortException;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.StreamingOutput;

/** Endpoints covering the ways Quarkus REST can produce a response. */
@Path("/http")
public class HttpResource {

    /** Response type with a sensitive field. */
    public record Account(String name, String password) {
    }

    @GET
    @Path("/json")
    @Produces(MediaType.APPLICATION_JSON)
    public Account json() {
        return new Account("jordi", "s3cr3t-value");
    }

    @GET
    @Path("/uni")
    @Produces(MediaType.TEXT_PLAIN)
    public Uni<String> uni() {
        return Uni.createFrom().completionStage(
            () -> CompletableFuture.supplyAsync(() -> "async", task -> new Thread(task, "other-thread").start())
        );
    }

    @GET
    @Path("/multi")
    @Produces(MediaType.TEXT_PLAIN)
    public Multi<String> multi() {
        return Multi.createFrom().items("one", "two");
    }

    @GET
    @Path("/blocking-uni")
    @Blocking
    @Produces(MediaType.TEXT_PLAIN)
    public Uni<String> blockingUni() {
        return uni();
    }

    @GET
    @Path("/stream")
    @Produces(MediaType.TEXT_PLAIN)
    public StreamingOutput stream() {
        return output -> output.write("streamed".getBytes(StandardCharsets.UTF_8));
    }

    @GET
    @Path("/file")
    @Produces(MediaType.TEXT_PLAIN)
    public File file() throws IOException {
        final java.nio.file.Path file = Files.createTempFile("jframe", ".txt");
        file.toFile().deleteOnExit();
        return Files.writeString(file, "0123456789").toFile();
    }

    @GET
    @Path("/writer-failure")
    @Produces(MediaType.TEXT_PLAIN)
    public StreamingOutput writerFailure() {
        return output -> {
            throw new IllegalStateException("writer failed");
        };
    }

    @GET
    @Path("/error")
    public String error() {
        throw new NotFoundException("missing");
    }

    @GET
    @Path("/invalid-page")
    public String invalidPage() {
        throw new InvalidPageException("pageNumber", -1);
    }

    @GET
    @Path("/invalid-sort")
    public String invalidSort() {
        throw new InvalidSortException("password", List.of("name"));
    }

    @GET
    @Path("/invalid-search")
    public String invalidSearch() {
        throw new InvalidSearchException("age", "abc", List.of("age"));
    }

    @POST
    @Path("/empty")
    public void empty() {
        // Responds 204 without a body
    }
}
