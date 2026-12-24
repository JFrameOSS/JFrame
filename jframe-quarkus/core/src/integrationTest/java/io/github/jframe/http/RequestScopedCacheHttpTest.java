package io.github.jframe.http;

import io.quarkus.test.QuarkusExtensionTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

@DisplayName("Quarkus HTTP - Request scoped cache")
class RequestScopedCacheHttpTest extends HttpTestSupport {

    @RegisterExtension
    static final QuarkusExtensionTest APPLICATION = application();

    @Test
    @DisplayName("Should keep values within one request and not share them with the next")
    void shouldKeepValuesWithinOneRequest() throws Exception {
        // When: Two requests each store a different account
        final String first = send("GET", "/cache/first").body();
        final String second = send("GET", "/cache/second").body();

        // Then: Each starts empty and sees the value another bean stored
        assertThat(first, is("0,1,true"));
        assertThat(second, is("0,1,true"));
    }
}
