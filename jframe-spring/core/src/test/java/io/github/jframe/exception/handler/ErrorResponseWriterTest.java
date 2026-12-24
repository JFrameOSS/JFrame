package io.github.jframe.exception.handler;

import io.github.jframe.exception.ApiStatus;
import io.github.jframe.exception.HttpException;
import io.github.jframe.exception.core.RateLimitExceededException;
import io.github.jframe.exception.core.ValidationException;
import io.github.jframe.logging.model.TransactionId;
import io.github.jframe.tests.spring.TestApplication;
import io.github.jframe.tests.spring.TestEnricherConfiguration;
import io.github.jframe.tests.spring.TestSecurityConfiguration;
import io.github.jframe.validation.ValidationResult;
import io.github.support.ProblemJson;
import io.github.support.fixtures.TestApiError;

import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

/**
 * Tests for {@link ErrorResponseWriter} used from servlet filters.
 *
 * <p>Runs inside an application context: the writer must use the application's JSON mapper and enrichers.
 */
@DisplayName("Spring Integration - Filter-level Error Response Writer")
@SpringBootTest(
    classes = TestApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "jframe.exception.type-base-uri=https://errors.example.com/",
        "jframe.logging.filters.transaction-id.enabled=true"
    }
)
@Import(
    {
        TestSecurityConfiguration.class,
        TestEnricherConfiguration.class
    }
)
public class ErrorResponseWriterTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @AfterEach
    public void clearTransactionId() {
        TransactionId.remove();
    }

    @Test
    @DisplayName("Should write same Problem Details as the handler, including enrichers")
    public void shouldWriteProblemDetailsWithEnrichersWhenCalledFromFilter() throws Exception {
        // Given: A filter request inside the application and a known transaction id
        final UUID txId = UUID.randomUUID();
        TransactionId.set(txId);
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/secure");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing an UNAUTHORIZED ApiError
        ErrorResponseWriter.write(
            request,
            response,
            new TestApiError("TOKEN_EXPIRED", "Token has expired", ApiStatus.UNAUTHORIZED)
        );

        // Then: Problem Details body, content type and enriched extensions
        ProblemJson.assertRfc9457(response.getContentAsString(), response.getStatus());
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(response.getStatus(), is(401));
        assertThat(response.getContentType(), startsWith(ProblemJson.PROBLEM_JSON));
        assertThat(body, hasEntry("type", "https://errors.example.com/TOKEN_EXPIRED"));
        assertThat(body, hasEntry("title", "Unauthorized"));
        assertThat(body, hasEntry("status", 401));
        assertThat(body, hasEntry("detail", "Token has expired"));
        assertThat(body, hasEntry("instance", "/api/secure"));
        assertThat(body, hasEntry("errorCode", "TOKEN_EXPIRED"));
        assertThat(body, hasEntry("txId", txId.toString()));
        assertThat(body, hasEntry("tenant", "acme"));
        assertThat(body, not(hasKey("statusCode")));
        assertThat(body, not(hasKey("method")));
    }

    @Test
    @DisplayName("Should write RFC 9457 conformant body when request has no URI")
    public void shouldWriteConformantBodyWhenRequestUriEmpty() throws Exception {
        // Given: A request without URI and no application context
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(null);
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing an error
        ErrorResponseWriter.write(request, response, new TestApiError("TOKEN_EXPIRED", "Token has expired", ApiStatus.UNAUTHORIZED));

        // Then: Optional members may be absent, body still conforms
        ProblemJson.assertRfc9457(response.getContentAsString(), 401);
    }

    @Test
    @DisplayName("Should write HttpException with its status, code and detail")
    public void shouldWriteHttpExceptionWithItsStatusCodeAndDetail() throws Exception {
        // Given: A business HttpException
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/orders");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing the exception
        ErrorResponseWriter.write(
            request,
            response,
            new HttpException(new TestApiError("ORDER_CLOSED", "Order is already closed", ApiStatus.CONFLICT))
        );

        // Then: Problem Details from the exception, enriched
        ProblemJson.assertRfc9457(response.getContentAsString(), response.getStatus());
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(response.getStatus(), is(409));
        assertThat(response.getContentType(), startsWith(ProblemJson.PROBLEM_JSON));
        assertThat(body, hasEntry("type", "https://errors.example.com/ORDER_CLOSED"));
        assertThat(body, hasEntry("errorCode", "ORDER_CLOSED"));
        assertThat(body, hasEntry("detail", "Order is already closed"));
        assertThat(body, hasEntry("instance", "/api/orders"));
        assertThat(body, hasEntry("tenant", "acme"));
    }

    @Test
    @DisplayName("Should never expose the wrapped cause message of an HttpException")
    public void shouldNotExposeCauseMessageWhenHttpExceptionHasCause() throws Exception {
        // Given: An HttpException wrapping a secret cause
        final String secret = "jdbc:postgresql://db/secret password=hunter2";
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/orders");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing the exception
        ErrorResponseWriter.write(
            request,
            response,
            new HttpException(
                new TestApiError("ORDER_CLOSED", "Order is already closed", ApiStatus.CONFLICT),
                new IllegalStateException(secret)
            )
        );

        // Then: Secret absent, detail from the exception
        assertThat(response.getContentAsString(), not(containsString("hunter2")));
        assertThat(ProblemJson.parse(response.getContentAsString()), hasEntry("detail", "Order is already closed"));
    }

    @Test
    @DisplayName("Should preserve rate-limit members when writing RateLimitExceededException")
    public void shouldPreserveRateLimitMembersWhenWritingRateLimitExceededException() throws Exception {
        // Given: A rate-limit exception
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/orders");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing the exception
        ErrorResponseWriter.write(
            request,
            response,
            new RateLimitExceededException(100, 0, OffsetDateTime.parse("2030-01-01T12:00:00Z"))
        );

        // Then: 429 with limit members
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(response.getStatus(), is(429));
        assertThat(body, hasEntry("limit", 100));
        assertThat(body, hasEntry("remaining", 0));
        assertThat(body, hasKey("resetDate"));
    }

    @ParameterizedTest(name = "application context={0}")
    @ValueSource(
        booleans = {
            true,
            false
        }
    )
    @DisplayName("Should send rate-limit headers and members for an exception typed as HttpException")
    public void shouldSendRateLimitHeadersAndMembers(final boolean withApplicationContext) throws Exception {
        // Given: A rate limit resetting in one minute, and a response with outdated rate-limit headers
        final OffsetDateTime resetDate = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(1);
        final HttpException exception = new RateLimitExceededException(100, 3, resetDate);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        List.of("X-RateLimit-Limit", "X-RateLimit-Remaining", "X-RateLimit-Reset", "Retry-After")
            .forEach(name -> response.addHeader(name, "outdated"));

        // When: Writing the exception
        ErrorResponseWriter.write(aRequest(withApplicationContext), response, exception);

        // Then: 429 with one current value per header
        assertThat(response.getStatus(), is(429));
        assertThat(response.getHeaders("X-RateLimit-Limit"), contains("100"));
        assertThat(response.getHeaders("X-RateLimit-Remaining"), contains("3"));
        assertThat(response.getHeaders("X-RateLimit-Reset"), contains(resetDate.toString()));
        assertThat(response.getHeaders("Retry-After"), hasSize(1));
        assertThat(Long.parseLong(response.getHeader("Retry-After")), is(both(greaterThan(30L)).and(lessThanOrEqualTo(60L))));

        // And: The body carries the same limits
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(body, hasEntry("errorCode", "RATE_LIMIT_EXCEEDED"));
        assertThat(body, hasEntry("limit", 100));
        assertThat(body, hasEntry("remaining", 3));
        assertThat(OffsetDateTime.parse((String) body.get("resetDate")).toInstant(), is(resetDate.toInstant()));
    }

    @ParameterizedTest(name = "application context={0}")
    @ValueSource(
        booleans = {
            true,
            false
        }
    )
    @DisplayName("Should leave out the reset headers without a reset date")
    public void shouldLeaveOutResetHeadersWithoutResetDate(final boolean withApplicationContext) throws Exception {
        // Given: A rate limit without a reset date
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing the exception
        ErrorResponseWriter.write(aRequest(withApplicationContext), response, new RateLimitExceededException(100, 0, null));

        // Then: Only the limit and remaining headers are sent
        assertThat(response.getHeader("X-RateLimit-Limit"), is("100"));
        assertThat(response.getHeader("X-RateLimit-Remaining"), is("0"));
        assertThat(response.containsHeader("X-RateLimit-Reset"), is(false));
        assertThat(response.containsHeader("Retry-After"), is(false));
    }

    @Test
    @DisplayName("Should preserve validation errors when writing ValidationException")
    public void shouldPreserveValidationErrorsWhenWritingValidationException() throws Exception {
        // Given: A validation exception with one violation
        final ValidationResult result = new ValidationResult();
        result.rejectValue("name", "name.required");
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "POST", "/api/orders");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing the exception
        ErrorResponseWriter.write(request, response, new ValidationException(result));

        // Then: 400 with VALIDATION_ERROR and the violation
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(response.getStatus(), is(400));
        assertThat(body, hasEntry("errorCode", "VALIDATION_ERROR"));
        assertThat((List<?>) body.get("errors"), contains(Map.of("field", "name", "code", "name.required")));
    }

    @Test
    @DisplayName("Should negotiate plain JSON for HttpException when client accepts only application/json")
    public void shouldNegotiateJsonForHttpExceptionWhenAcceptIsJson() throws Exception {
        // Given: A client accepting only application/json
        final MockHttpServletRequest request =
            new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/orders");
        request.addHeader("Accept", "application/json");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing an HttpException
        ErrorResponseWriter.write(
            request,
            response,
            new HttpException(new TestApiError("ORDER_CLOSED", "Order is already closed", ApiStatus.CONFLICT))
        );

        // Then: Same content type as the ApiError overload would use
        assertThat(response.getContentType(), startsWith("application/json"));
    }

    @Test
    @DisplayName("Should write HttpException without application context and without leaking the cause")
    public void shouldWriteHttpExceptionWhenNoApplicationContext() throws Exception {
        // Given: A request outside any web application context and a secret cause
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/orders");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // When: Writing via the fallback path
        ErrorResponseWriter.write(
            request,
            response,
            new HttpException(
                new TestApiError("ORDER_CLOSED", "Order is already closed", ApiStatus.CONFLICT),
                new IllegalStateException("password=hunter2")
            )
        );

        // Then: Conformant body from the exception
        ProblemJson.assertRfc9457(response.getContentAsString(), 409);
        final Map<String, Object> body = ProblemJson.parse(response.getContentAsString());
        assertThat(body, hasEntry("errorCode", "ORDER_CLOSED"));
        assertThat(body, hasEntry("detail", "Order is already closed"));
        assertThat(response.getContentAsString(), not(containsString("hunter2")));
    }

    @Test
    @DisplayName("Should not deprecate the HttpException overload")
    public void shouldNotDeprecateHttpExceptionOverload() throws Exception {
        // Given: The HttpException overload
        final Method method =
            ErrorResponseWriter.class.getMethod("write", HttpServletRequest.class, HttpServletResponse.class, HttpException.class);

        // When: Reading its deprecation
        final Deprecated deprecated = method.getAnnotation(Deprecated.class);

        // Then: Not deprecated
        assertThat(deprecated, is(nullValue()));
    }

    private MockHttpServletRequest aRequest(final boolean withApplicationContext) {
        return withApplicationContext
            ? new MockHttpServletRequest(webApplicationContext.getServletContext(), "GET", "/api/orders")
            : new MockHttpServletRequest("GET", "/api/orders");
    }
}
