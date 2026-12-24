package io.github.jframe.exception.handler.enricher;

import io.github.jframe.exception.resource.ErrorResponseResource;
import io.github.support.ProblemJson;
import io.github.support.ProblemJson.ClientError;
import io.github.support.UnitTest;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.WebRequest;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;

/**
 * Pins the shared 4xx list to Spring; the Quarkus enricher is tested against the same list.
 */
@DisplayName("Unit Test - Error Code Response Enricher")
class ErrorCodeResponseEnricherTest extends UnitTest {

    private final ErrorCodeResponseEnricher enricher = new ErrorCodeResponseEnricher();

    static List<ClientError> clientErrors() {
        return ProblemJson.clientErrors();
    }

    @ParameterizedTest
    @MethodSource("clientErrors")
    @DisplayName("Should return the errorCode and detail of the shared list")
    void shouldMatchSharedListWhenStatusIsClientError(final ClientError expected) {
        // Given: A framework exception without its own error code
        final RuntimeException exception = new RuntimeException("internal message");
        final ErrorResponseResource resource = new ErrorResponseResource(exception);

        // When: Enriching the response
        enricher.doEnrich(resource, exception, mock(WebRequest.class), HttpStatus.valueOf(expected.status()));

        // Then: Error code and detail match the shared list
        assertThat(new ClientError(expected.status(), resource.getErrorCode(), resource.getDetail()), is(equalTo(expected)));
    }

    @Test
    @DisplayName("Should list every 4xx status known to Spring exactly once")
    void shouldListEveryClientErrorKnownToSpring() {
        // Given: Every 4xx status of Spring; deprecated aliases share their status
        final List<Integer> known = Arrays.stream(HttpStatus.values())
            .filter(HttpStatus::is4xxClientError)
            .map(HttpStatus::value)
            .distinct()
            .toList();

        // When: Listing the statuses of the shared list
        final List<Integer> listed = clientErrors().stream().map(ClientError::status).toList();

        // Then: Both are identical
        assertThat(listed, is(equalTo(known)));
    }
}
