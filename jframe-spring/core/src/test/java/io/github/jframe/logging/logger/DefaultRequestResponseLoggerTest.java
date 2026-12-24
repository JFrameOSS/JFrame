package io.github.jframe.logging.logger;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.jframe.autoconfigure.properties.LoggingProperties;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.voter.MediaTypeVoter;
import io.github.support.UnitTest;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.client.MockClientHttpRequest;

import static io.github.jframe.logging.ecs.EcsFieldNames.CALL_REQUEST_URI;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

/**
 * Unit tests for {@link DefaultRequestResponseLogger}.
 */
@DisplayName("Unit Test - Spring DefaultRequestResponseLogger")
public class DefaultRequestResponseLoggerTest extends UnitTest {

    private static final String MASKED_URL = "https://api.example.com/api/orders?access_token=***&page=2";

    private final Logger logbackLogger = (Logger) LoggerFactory.getLogger(DefaultRequestResponseLogger.class);

    private final ListAppender<ILoggingEvent> appender = new MdcCapturingAppender();

    private Level originalLevel;

    private DefaultRequestResponseLogger logger;

    @BeforeEach
    @Override
    public void setUp() {
        final PasswordMasker passwordMasker = new PasswordMasker(List.of("password"));
        logger = new DefaultRequestResponseLogger(
            new HttpRequestResponseHeadersLogger(passwordMasker),
            new HttpRequestResponseBodyLogger(passwordMasker, new LoggingProperties()),
            new HttpRequestResponseDebugLogger(),
            new MediaTypeVoter(List.of(), true),
            new MediaTypeVoter(List.of(), false),
            passwordMasker
        );
        originalLevel = logbackLogger.getLevel();
        logbackLogger.setLevel(Level.DEBUG);
        appender.start();
        logbackLogger.addAppender(appender);
    }

    @AfterEach
    public void tearDown() {
        logbackLogger.detachAppender(appender);
        logbackLogger.setLevel(originalLevel);
    }

    @Test
    @DisplayName("Should mask URL credentials of outbound request in messages and URI tag")
    public void shouldMaskUrlCredentialsOfOutboundRequestInMessagesAndUriTag() {
        // Given: An outbound URL with user info, a token and a harmless parameter
        final URI uri = URI.create("https://user:secret-pass@api.example.com/api/orders?access_token=secret-token&page=2");
        final MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, uri);

        // When: Logging the outbound request
        logger.logRequest(request, new byte[0]);

        // Then: The call line, the debug output and the tag only contain the masked URL
        final List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages, hasSize(2));
        assertThat(messages, everyItem(containsString("GET " + MASKED_URL)));
        assertThat(messages.toString().contains("secret-"), is(false));

        final List<String> uriTags = appender.list.stream()
            .map(event -> event.getMDCPropertyMap().get(CALL_REQUEST_URI.getKey()))
            .toList();
        assertThat(uriTags, everyItem(is(MASKED_URL)));
    }

    /** Captures the MDC while logging, because the logger clears its tags afterwards. */
    private static final class MdcCapturingAppender extends ListAppender<ILoggingEvent> {

        @Override
        protected void append(final ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    }
}
