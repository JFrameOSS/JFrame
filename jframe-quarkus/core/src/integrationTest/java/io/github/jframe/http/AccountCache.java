package io.github.jframe.http;

import io.github.jframe.cache.RequestScopedCache;

import jakarta.enterprise.context.RequestScoped;

/** Application cache that declares its own scope. */
@RequestScoped
public class AccountCache extends RequestScopedCache<String, HttpResource.Account> {

    @Override
    protected String getId(final HttpResource.Account account) {
        return account.name();
    }
}
