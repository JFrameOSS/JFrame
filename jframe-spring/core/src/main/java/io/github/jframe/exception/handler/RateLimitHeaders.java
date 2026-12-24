package io.github.jframe.exception.handler;

import io.github.jframe.exception.core.RateLimitExceededException;
import lombok.experimental.UtilityClass;

import java.time.Instant;

import org.springframework.http.HttpHeaders;

import static io.github.jframe.util.constants.Constants.Headers.X_RATELIMIT_LIMIT;
import static io.github.jframe.util.constants.Constants.Headers.X_RATELIMIT_REMAINING;
import static io.github.jframe.util.constants.Constants.Headers.X_RATELIMIT_RESET;

/** Response headers of a {@link RateLimitExceededException}. */
@UtilityClass
class RateLimitHeaders {

    /** Leaves out {@code X-RateLimit-Reset} and {@code Retry-After} without a reset date. */
    static HttpHeaders of(final RateLimitExceededException exception) {
        final HttpHeaders headers = new HttpHeaders();
        headers.set(X_RATELIMIT_LIMIT, String.valueOf(exception.getLimit()));
        headers.set(X_RATELIMIT_REMAINING, String.valueOf(exception.getRemaining()));
        if (exception.getResetDate() != null) {
            headers.set(X_RATELIMIT_RESET, exception.getResetDate().toString());
        }
        exception.retryAfterSeconds(Instant.now())
            .ifPresent(seconds -> headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(seconds)));
        return headers;
    }
}
