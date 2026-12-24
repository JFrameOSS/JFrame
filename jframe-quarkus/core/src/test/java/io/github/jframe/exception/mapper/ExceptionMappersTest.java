package io.github.jframe.exception.mapper;

import io.github.jframe.exception.ApiStatus;
import io.github.jframe.exception.HttpException;
import io.github.jframe.exception.core.BadRequestException;
import io.github.jframe.exception.core.RateLimitExceededException;
import io.github.jframe.exception.core.ValidationException;
import io.github.jframe.exception.page.InvalidPageException;
import io.github.jframe.exception.search.InvalidSearchException;
import io.github.jframe.exception.sort.InvalidSortException;
import io.github.jframe.validation.ValidationError;
import io.github.jframe.validation.ValidationResult;
import io.github.support.UnitTest;
import io.github.support.fixtures.TestApiError;

import java.time.OffsetDateTime;
import java.util.List;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.both;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Tests for Quarkus exception mapper classes.
 *
 * <p>Verifies the exception mapper functionality including:
 * <ul>
 * <li>HttpException mapping with correct JAX-RS status codes</li>
 * <li>HttpException with errorCode via ApiError constructor mapping to dynamic status</li>
 * <li>ValidationException mapping with BAD_REQUEST status</li>
 * <li>RateLimitExceededException mapping with TOO_MANY_REQUESTS status and headers</li>
 * <li>Fallback Throwable mapping with INTERNAL_SERVER_ERROR status</li>
 * </ul>
 */
@DisplayName("Quarkus - Exception Mappers")
public class ExceptionMappersTest extends UnitTest {

    // -------------------------------------------------------------------------
    // HttpExceptionMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map HttpException to correct JAX-RS status code")
    public void shouldMapHttpExceptionToCorrectJaxRsStatus() {
        // Given: A Quarkus HttpExceptionMapper and a BAD_REQUEST HttpException
        final HttpExceptionMapper mapper = new HttpExceptionMapper();
        final HttpException exception = new BadRequestException();

        // When: Mapping the exception to a response
        final Response response = mapper.toResponse(exception);

        // Then: Response has 400 BAD_REQUEST status
        assertThat(response, is(notNullValue()));
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
    }

    @Test
    @DisplayName("Should map HttpException response with application/problem+json media type")
    public void shouldMapHttpExceptionResponseBodyAsJson() {
        // Given: A Quarkus HttpExceptionMapper and an HttpException
        final HttpExceptionMapper mapper = new HttpExceptionMapper();
        final HttpException exception = new BadRequestException();

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response entity is present with Problem Details media type
        assertThat(response.getEntity(), is(notNullValue()));
        assertThat(response.getMediaType().toString(), is(equalTo("application/problem+json")));
    }

    @Test
    @DisplayName("Should map HttpException to NOT_FOUND status when exception is 404")
    public void shouldMapHttpExceptionToNotFoundStatus() {
        // Given: A Quarkus HttpExceptionMapper and a NOT_FOUND HttpException
        final HttpExceptionMapper mapper = new HttpExceptionMapper();
        final HttpException exception = new io.github.jframe.exception.core.ResourceNotFoundException();

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response has 404 NOT_FOUND status
        assertThat(response.getStatus(), is(equalTo(Response.Status.NOT_FOUND.getStatusCode())));
    }

    // -------------------------------------------------------------------------
    // HttpExceptionMapper — ApiError constructor
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map HttpException with errorCode via ApiError constructor to dynamic status")
    public void shouldMapHttpExceptionWithErrorCodeToDynamicStatus() {
        // Given: An HttpException constructed from an ApiError with CONFLICT status
        final HttpExceptionMapper mapper = new HttpExceptionMapper();
        final HttpException exception = new HttpException(new TestApiError("ERR_001", "test", ApiStatus.CONFLICT));

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response has 409 CONFLICT status with non-null body
        assertThat(response.getStatus(), is(equalTo(Response.Status.CONFLICT.getStatusCode())));
        assertThat(response.getEntity(), is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // ValidationExceptionMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map ValidationException to BAD_REQUEST status")
    public void shouldMapValidationExceptionToBadRequestStatus() {
        // Given: A Quarkus ValidationExceptionMapper and a ValidationException
        final ValidationExceptionMapper mapper = new ValidationExceptionMapper();
        final ValidationResult validationResult = new ValidationResult();
        validationResult.addError(new ValidationError("field1", "REQUIRED"));
        final ValidationException exception = new ValidationException(validationResult);

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response has 400 BAD_REQUEST status
        assertThat(response, is(notNullValue()));
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
    }

    @Test
    @DisplayName("Should map ValidationException with multiple errors")
    public void shouldMapValidationExceptionWithMultipleErrors() {
        // Given: A ValidationException with multiple errors
        final ValidationExceptionMapper mapper = new ValidationExceptionMapper();
        final ValidationResult validationResult = new ValidationResult();
        validationResult.addError(new ValidationError("field1", "REQUIRED"));
        validationResult.addError(new ValidationError("field2", "INVALID_FORMAT"));
        final ValidationException exception = new ValidationException(validationResult);

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response is valid with BAD_REQUEST status
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
        assertThat(response.getEntity(), is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // RateLimitExceededExceptionMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map RateLimitExceededException to TOO_MANY_REQUESTS status")
    public void shouldMapRateLimitExceededExceptionToTooManyRequestsStatus() {
        // Given: A Quarkus RateLimitExceededExceptionMapper and the exception with details
        final RateLimitExceededExceptionMapper mapper = new RateLimitExceededExceptionMapper();
        final int limit = 100;
        final int remaining = 0;
        final OffsetDateTime resetDate = OffsetDateTime.now().plusMinutes(5);
        final RateLimitExceededException exception = new RateLimitExceededException(limit, remaining, resetDate);

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Response has 429 TOO_MANY_REQUESTS status
        assertThat(response, is(notNullValue()));
        assertThat(response.getStatus(), is(equalTo(429)));
    }

    @Test
    @DisplayName("Should include X-RateLimit headers in response for rate limit exception")
    public void shouldIncludeRateLimitHeadersInResponse() {
        // Given: A RateLimitExceededExceptionMapper and exception with rate limit metadata
        final RateLimitExceededExceptionMapper mapper = new RateLimitExceededExceptionMapper();
        final int limit = 50;
        final int remaining = 0;
        final OffsetDateTime resetDate = OffsetDateTime.now().plusMinutes(1);
        final RateLimitExceededException exception = new RateLimitExceededException(limit, remaining, resetDate);

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: X-RateLimit headers are present in the response
        assertThat(response.getHeaderString("X-RateLimit-Limit"), is(equalTo(String.valueOf(limit))));
        assertThat(response.getHeaderString("X-RateLimit-Remaining"), is(equalTo(String.valueOf(remaining))));
    }

    @Test
    @DisplayName("Should include Retry-After header with the seconds until the reset date")
    public void shouldIncludeRetryAfterHeaderWithSecondsUntilResetDate() {
        // Given: An exception that resets in one minute
        final RateLimitExceededException exception = new RateLimitExceededException(50, 0, OffsetDateTime.now().plusMinutes(1));

        // When: Mapping the exception
        final Response response = new RateLimitExceededExceptionMapper().toResponse(exception);

        // Then: Retry-After holds the remaining seconds
        final String retryAfter = response.getHeaderString("Retry-After");
        assertThat(retryAfter, is(notNullValue()));
        assertThat(Long.parseLong(retryAfter), is(both(greaterThan(30L)).and(lessThanOrEqualTo(60L))));
    }

    @Test
    @DisplayName("Should not include X-RateLimit-Reset and Retry-After headers when resetDate is null")
    public void shouldNotIncludeResetHeaderWhenResetDateIsNull() {
        // Given: A RateLimitExceededExceptionMapper with null reset date
        final RateLimitExceededExceptionMapper mapper = new RateLimitExceededExceptionMapper();
        final RateLimitExceededException exception = new RateLimitExceededException(10, 0, null);

        // When: Mapping the exception
        final Response response = mapper.toResponse(exception);

        // Then: Both headers are absent
        assertThat(response.getStatus(), is(equalTo(429)));
        assertThat(response.getHeaderString("X-RateLimit-Reset"), is(equalTo(null)));
        assertThat(response.getHeaderString("Retry-After"), is(equalTo(null)));
    }

    // -------------------------------------------------------------------------
    // InvalidSortExceptionMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map InvalidSortException to BAD_REQUEST status")
    public void shouldMapInvalidSortExceptionToBadRequestStatus() {
        // Given
        final InvalidSortExceptionMapper mapper = new InvalidSortExceptionMapper();
        final var ex = new InvalidSortException("badField", List.of("name", "createdAt"));

        // When
        final Response response = mapper.toResponse(ex);

        // Then
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
    }

    @Test
    @DisplayName("Should include a non-null response body for InvalidSortException")
    public void shouldIncludeNonNullBodyForInvalidSortException() {
        // Given
        final InvalidSortExceptionMapper mapper = new InvalidSortExceptionMapper();
        final var ex = new InvalidSortException("unknownField", List.of("id", "name"));

        // When
        final Response response = mapper.toResponse(ex);

        // Then: entity is present (CDI not wired in unit test — falls back to ErrorResponseResource)
        assertThat(response.getEntity(), is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // InvalidSearchExceptionMapper / InvalidPageExceptionMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map InvalidSearchException to BAD_REQUEST with body")
    public void shouldMapInvalidSearchExceptionToBadRequestWithBody() {
        // Given: An InvalidSearchException
        final InvalidSearchExceptionMapper mapper = new InvalidSearchExceptionMapper();
        final InvalidSearchException exception = new InvalidSearchException("age", "abc", List.of("age"));

        // When: Mapping
        final Response response = mapper.toResponse(exception);

        // Then: 400 with a body
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
        assertThat(response.getEntity(), is(notNullValue()));
    }

    @Test
    @DisplayName("Should map InvalidPageException to BAD_REQUEST with body")
    public void shouldMapInvalidPageExceptionToBadRequestWithBody() {
        // Given: An InvalidPageException
        final InvalidPageExceptionMapper mapper = new InvalidPageExceptionMapper();
        final InvalidPageException exception = new InvalidPageException("pageNumber", -5);

        // When: Mapping
        final Response response = mapper.toResponse(exception);

        // Then: 400 with a body
        assertThat(response.getStatus(), is(equalTo(Response.Status.BAD_REQUEST.getStatusCode())));
        assertThat(response.getEntity(), is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // ThrowableMapper
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should map generic Throwable to INTERNAL_SERVER_ERROR status")
    public void shouldMapGenericThrowableToInternalServerErrorStatus() {
        // Given: A Quarkus ThrowableMapper and a generic RuntimeException
        final ThrowableMapper mapper = new ThrowableMapper();
        final Throwable throwable = new RuntimeException("Unexpected error");

        // When: Mapping the throwable
        final Response response = mapper.toResponse(throwable);

        // Then: Response has 500 INTERNAL_SERVER_ERROR status
        assertThat(response, is(notNullValue()));
        assertThat(response.getStatus(), is(equalTo(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())));
    }

    @Test
    @DisplayName("Should map Error subclass to INTERNAL_SERVER_ERROR status")
    public void shouldMapErrorSubclassToInternalServerErrorStatus() {
        // Given: A Quarkus ThrowableMapper and an OutOfMemoryError
        final ThrowableMapper mapper = new ThrowableMapper();
        final Throwable error = new OutOfMemoryError("Out of memory");

        // When: Mapping the error
        final Response response = mapper.toResponse(error);

        // Then: Response has 500 INTERNAL_SERVER_ERROR status
        assertThat(response.getStatus(), is(equalTo(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())));
        assertThat(response.getEntity(), is(notNullValue()));
    }
}
