package io.github.jframe.exception.core;

import io.github.jframe.exception.HttpException;
import io.github.jframe.exception.JFrameErrorCode;
import lombok.Getter;

import java.io.Serial;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.OptionalLong;

/**
 * Exception thrown when a rate limit has been exceeded (429 Too Many Requests).
 *
 * <p>Carries rate limit metadata for populating standard response headers:
 * {@code X-RateLimit-Limit}, {@code X-RateLimit-Remaining}, {@code X-RateLimit-Reset}, {@code Retry-After}.
 */
@Getter
public class RateLimitExceededException extends HttpException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int limit;

    private final int remaining;

    private final OffsetDateTime resetDate;

    /** Constructs a new {@code RateLimitExceededException} with rate limit details. */
    public RateLimitExceededException(final int limit, final int remaining, final OffsetDateTime resetDate) {
        super(JFrameErrorCode.RATE_LIMIT_EXCEEDED);
        this.limit = limit;
        this.remaining = remaining;
        this.resetDate = resetDate;
    }

    /** Constructs a new {@code RateLimitExceededException} with cause and rate limit details. */
    public RateLimitExceededException(final Throwable cause,
                                      final int limit,
                                      final int remaining,
                                      final OffsetDateTime resetDate) {
        super(JFrameErrorCode.RATE_LIMIT_EXCEEDED, cause);
        this.limit = limit;
        this.remaining = remaining;
        this.resetDate = resetDate;
    }

    /**
     * Returns the {@code Retry-After} value.
     *
     * @param now the current time
     * @return whole seconds until the reset date, rounded up and at least 1; empty without a reset date
     */
    public OptionalLong retryAfterSeconds(final Instant now) {
        if (resetDate == null) {
            return OptionalLong.empty();
        }
        final Duration untilReset = Duration.between(now, resetDate.toInstant());
        final long roundedUp = untilReset.getNano() > 0 ? untilReset.getSeconds() + 1 : untilReset.getSeconds();
        return OptionalLong.of(Math.max(1, roundedUp));
    }
}
