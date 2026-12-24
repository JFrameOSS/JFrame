package io.github.jframe.exception.core;

import io.github.jframe.exception.ApiStatus;
import io.github.support.UnitTest;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.OptionalLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * Tests for {@link RateLimitExceededException}.
 *
 * <p>Verifies the RateLimitExceededException functionality including:
 * <ul>
 * <li>Constructor variations (rate limit details, cause + rate limit details)</li>
 * <li>HTTP status is always TOO_MANY_REQUESTS (429)</li>
 * <li>Rate limit metadata (limit, remaining, resetDate) is correctly stored</li>
 * <li>Error code and reason are set from JFrameErrorCode.RATE_LIMIT_EXCEEDED</li>
 * </ul>
 */
@DisplayName("Exception Hierarchy - Rate Limit Exceeded Exception")
public class RateLimitExceededExceptionTest extends UnitTest {

    private static final int LIMIT = 100;
    private static final int REMAINING = 0;
    private static final OffsetDateTime RESET_DATE = OffsetDateTime.now().plusMinutes(5);

    @Test
    @DisplayName("Should create exception with rate limit details and TOO_MANY_REQUESTS status")
    public void shouldCreateExceptionWithRateLimitDetails() {
        // Given: Rate limit details

        // When: Creating exception with rate limit details
        final RateLimitExceededException exception = new RateLimitExceededException(LIMIT, REMAINING, RESET_DATE);

        // Then: Exception is created with TOO_MANY_REQUESTS status and correct rate limit details
        assertThat(exception.getHttpStatus(), is(equalTo(ApiStatus.TOO_MANY_REQUESTS)));
        assertThat(exception.getLimit(), is(equalTo(LIMIT)));
        assertThat(exception.getRemaining(), is(equalTo(REMAINING)));
        assertThat(exception.getResetDate(), is(equalTo(RESET_DATE)));
        assertThat(exception.getMessage(), is(nullValue()));
        assertThat(exception.getCause(), is(nullValue()));
    }

    @Test
    @DisplayName("Should create exception with cause and rate limit details")
    public void shouldCreateExceptionWithCauseAndRateLimitDetails() {
        // Given: A root cause exception and rate limit details
        final Throwable cause = new IllegalStateException("Too many requests");

        // When: Creating exception with cause and rate limit details
        final RateLimitExceededException exception = new RateLimitExceededException(cause, LIMIT, REMAINING, RESET_DATE);

        // Then: Exception is created with TOO_MANY_REQUESTS status, cause, error code and rate limit details
        assertThat(exception.getHttpStatus(), is(equalTo(ApiStatus.TOO_MANY_REQUESTS)));
        assertThat(exception.getCause(), is(equalTo(cause)));
        assertThat(exception.getErrorCode(), is(equalTo("RATE_LIMIT_EXCEEDED")));
        assertThat(exception.getErrorReason(), is(equalTo("Rate limit exceeded")));
        assertThat(exception.getLimit(), is(equalTo(LIMIT)));
        assertThat(exception.getRemaining(), is(equalTo(REMAINING)));
        assertThat(exception.getResetDate(), is(equalTo(RESET_DATE)));
    }

    @Test
    @DisplayName("Should handle null resetDate")
    public void shouldHandleNullResetDate() {
        // Given: A null reset date

        // When: Creating exception with null reset date
        final RateLimitExceededException exception = new RateLimitExceededException(LIMIT, REMAINING, null);

        // Then: Exception is created with null resetDate
        assertThat(exception.getHttpStatus(), is(equalTo(ApiStatus.TOO_MANY_REQUESTS)));
        assertThat(exception.getLimit(), is(equalTo(LIMIT)));
        assertThat(exception.getRemaining(), is(equalTo(REMAINING)));
        assertThat(exception.getResetDate(), is(nullValue()));
    }

    @ParameterizedTest(name = "reset at {0} -> {1}")
    @CsvSource(
        {
            "2030-01-01T12:00:30Z, 30",
            "2030-01-01T14:00:30+02:00, 30",
            "2030-01-01T12:00:29.000000001Z, 30",
            "2030-01-01T12:00:00.5Z, 1",
            "2030-01-01T12:00:00Z, 1",
            "2030-01-01T11:59:00Z, 1"
        }
    )
    @DisplayName("Should round retry-after up to whole seconds with a minimum of one")
    public void shouldRoundRetryAfterUpToWholeSecondsWithMinimumOfOne(final OffsetDateTime resetDate, final long expected) {
        // Given: A reset date and a fixed current time
        final Instant now = Instant.parse("2030-01-01T12:00:00Z");
        final RateLimitExceededException exception = new RateLimitExceededException(LIMIT, REMAINING, resetDate);

        // When: Calculating the seconds until the reset
        final OptionalLong retryAfter = exception.retryAfterSeconds(now);

        // Then: Whole seconds, rounded up, never below one
        assertThat(retryAfter, is(equalTo(OptionalLong.of(expected))));
    }

    @Test
    @DisplayName("Should have no retry-after without a reset date")
    public void shouldHaveNoRetryAfterWithoutResetDate() {
        // Given: An exception without a reset date
        final RateLimitExceededException exception = new RateLimitExceededException(LIMIT, REMAINING, null);

        // When: Calculating the seconds until the reset
        final OptionalLong retryAfter = exception.retryAfterSeconds(Instant.EPOCH);

        // Then: There is no value
        assertThat(retryAfter, is(equalTo(OptionalLong.empty())));
    }
}
