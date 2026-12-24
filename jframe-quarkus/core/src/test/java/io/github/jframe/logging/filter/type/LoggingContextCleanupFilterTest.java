package io.github.jframe.logging.filter.type;

import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.filter.FilterConfig;
import io.github.jframe.logging.logger.RequestResponseLogger;
import io.github.jframe.logging.model.RequestId;
import io.github.jframe.logging.model.TransactionId;
import io.github.jframe.logging.voter.FilterVoter;
import io.github.support.UnitTest;

import java.util.UUID;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;

import static io.github.jframe.logging.ecs.EcsFieldNames.REQUEST_ID;
import static io.github.jframe.logging.ecs.EcsFieldNames.TX_ID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Tests for {@link LoggingContextCleanupFilter}. */
@DisplayName("Quarkus Logging Filters - Logging Context Cleanup Filter")
public class LoggingContextCleanupFilterTest extends UnitTest {

    @Mock
    private RequestResponseLogger requestResponseLogger;

    @Mock
    private FilterVoter filterVoter;

    @Mock
    private FilterConfig filterConfig;

    @Mock
    private FilterConfig.RequestResponseConfig requestResponseConfig;

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private ContainerResponseContext responseContext;

    @AfterEach
    public void tearDown() {
        TransactionId.remove();
        RequestId.remove();
        EcsFields.clear();
    }

    @ParameterizedTest(name = "request-response enabled={0}, DEBUG={1}")
    @CsvSource(
        {
            "true, true",
            "true, false",
            "false, true"
        }
    )
    @DisplayName("Should clear ids and MDC only after the request response filter has run")
    public void shouldClearIdsAndMdcAfterTheRequestResponseFilter(final boolean enabled, final boolean debug) throws Exception {
        // Given: A populated context and a request response filter in the given state
        when(filterConfig.requestResponse()).thenReturn(requestResponseConfig);
        when(requestResponseConfig.enabled()).thenReturn(enabled);
        lenient().when(requestResponseLogger.isDebugEnabled()).thenReturn(debug);
        lenient().when(filterVoter.enabled(requestContext)).thenReturn(true);
        populateContext(UUID.randomUUID(), UUID.randomUUID());

        // When: The request response filter handles the response
        new RequestResponseLogFilter(requestResponseLogger, filterVoter, filterConfig).filter(requestContext, responseContext);

        // Then: The id is still available to the filters after it
        assertThat(TransactionId.get(), is(EcsFields.get(TX_ID)));

        // When: The cleanup filter handles the response
        new LoggingContextCleanupFilter().filter(requestContext, responseContext);

        // Then: Everything is cleared
        assertThat(TransactionId.get(), is(nullValue()));
        assertThat(RequestId.get(), is(nullValue()));
        assertThat(EcsFields.get(TX_ID), is(nullValue()));
        assertThat(EcsFields.get(REQUEST_ID), is(nullValue()));
    }

    @Test
    @DisplayName("Should clear stale ids of another request when the response resumes on a different thread")
    public void shouldClearStaleIdsWhenTheResponseResumesOnADifferentThread() {
        // Given: The thread carries stale ids that differ from the MDC of the current request
        populateContext(UUID.randomUUID(), UUID.randomUUID());
        TransactionId.set(UUID.randomUUID());
        RequestId.set(UUID.randomUUID());

        // When: The cleanup filter handles the response
        new LoggingContextCleanupFilter().filter(requestContext, responseContext);

        // Then: The stale ids are cleared
        assertThat(TransactionId.get(), is(nullValue()));
        assertThat(RequestId.get(), is(nullValue()));
    }

    @Test
    @DisplayName("Should clear the ids of the ended request")
    public void shouldClearTheIdsOfTheEndedRequest() {
        // Given: Ids belonging to the ended request
        populateContext(UUID.randomUUID(), UUID.randomUUID());

        // When: The response ends
        LoggingContextCleanupFilter.clearEndedRequest();

        // Then: Everything is cleared
        assertThat(TransactionId.get(), is(nullValue()));
        assertThat(RequestId.get(), is(nullValue()));
        assertThat(EcsFields.get(TX_ID), is(nullValue()));
    }

    @Test
    @DisplayName("Should keep the ids of another request on the same thread")
    public void shouldKeepTheIdsOfAnotherRequestOnTheSameThread() {
        // Given: The thread already carries the ids of a newer request
        populateContext(UUID.randomUUID(), UUID.randomUUID());
        final UUID otherTransactionId = UUID.randomUUID();
        final UUID otherRequestId = UUID.randomUUID();
        TransactionId.set(otherTransactionId);
        RequestId.set(otherRequestId);

        // When: The older response ends
        LoggingContextCleanupFilter.clearEndedRequest();

        // Then: The newer ids survive
        assertThat(TransactionId.get(), is(otherTransactionId.toString()));
        assertThat(RequestId.get(), is(otherRequestId.toString()));
    }

    private static void populateContext(final UUID transactionId, final UUID requestId) {
        TransactionId.set(transactionId);
        RequestId.set(requestId);
        EcsFields.tag(TX_ID, transactionId.toString());
        EcsFields.tag(REQUEST_ID, requestId.toString());
    }
}
