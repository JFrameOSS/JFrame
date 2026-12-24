package io.github.jframe.http;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Writes to the cache of the current request. */
@ApplicationScoped
public class AccountWriter {

    @Inject
    AccountCache cache;

    void write(final String name) {
        cache.put(new HttpResource.Account(name, "secret"));
    }
}
