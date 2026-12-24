package io.github.jframe.exception.enricher;

import io.github.jframe.exception.resource.ErrorResponseResource;
import io.github.support.ProblemJson;
import io.github.support.ProblemJson.ClientError;
import io.github.support.UnitTest;

import java.util.List;
import jakarta.ws.rs.container.ContainerRequestContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;

/**
 * Compares the Quarkus enricher with the shared 4xx list, which the Spring tests pin to Spring.
 */
@DisplayName("Unit Test - Error Code Response Enricher")
class ErrorCodeResponseEnricherTest extends UnitTest {

    private final ErrorCodeResponseEnricher enricher = new ErrorCodeResponseEnricher();

    static List<ClientError> clientErrors() {
        return ProblemJson.clientErrors();
    }

    @ParameterizedTest
    @MethodSource("clientErrors")
    @DisplayName("Should return the same errorCode and detail as Spring")
    void shouldMatchSpringWhenStatusIsClientError(final ClientError expected) {
        // When: Enriching a framework exception with a status known to Spring
        final ClientError actual = enrich(expected.status());

        // Then: Error code and detail match the shared list
        assertThat(actual, is(equalTo(expected)));
    }

    @Test
    @DisplayName("Should return the number without detail when Spring does not know the status")
    void shouldReturnNumberWhenStatusIsUnknown() {
        // When: Enriching with a 4xx status unknown to Spring
        final ClientError actual = enrich(499);

        // Then: The number is the error code
        assertThat(actual, is(equalTo(new ClientError(499, "499", null))));
    }

    private ClientError enrich(final int status) {
        final RuntimeException exception = new RuntimeException("internal message");
        final ErrorResponseResource resource = new ErrorResponseResource(exception);
        enricher.doEnrich(resource, exception, mock(ContainerRequestContext.class), status);
        return new ClientError(status, resource.getErrorCode(), resource.getDetail());
    }
}
