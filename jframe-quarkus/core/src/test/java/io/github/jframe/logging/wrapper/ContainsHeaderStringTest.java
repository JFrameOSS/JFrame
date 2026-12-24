package io.github.jframe.logging.wrapper;

import io.github.support.UnitTest;

import java.io.IOException;
import java.util.function.Predicate;
import java.util.stream.Stream;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Tests {@code containsHeaderString} on both caching contexts. */
@DisplayName("Unit Test - containsHeaderString")
public class ContainsHeaderStringTest extends UnitTest {

    private static final String HEADER = "Cache-Control";
    private static final String COMMA = ",";

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should match a single value")
    public void shouldMatchSingleValue(final ContextFactory factory) throws IOException {
        // Given: A header with one value
        final HeaderLookup context = factory.withHeader("no-store");

        // When / Then: The value matches
        assertThat(context.containsHeaderString(HEADER, COMMA, "no-store"::equals), is(true));
    }

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should not match when no value satisfies the predicate")
    public void shouldNotMatchOtherValue(final ContextFactory factory) throws IOException {
        // Given: A header without the wanted value
        final HeaderLookup context = factory.withHeader("no-cache, private");

        // When / Then: Nothing matches
        assertThat(context.containsHeaderString(HEADER, COMMA, "no-store"::equals), is(false));
    }

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should not match a missing header")
    public void shouldNotMatchMissingHeader(final ContextFactory factory) throws IOException {
        // Given: No header
        final HeaderLookup context = factory.withHeader(null);

        // When / Then: Even an always-true predicate does not match
        assertThat(context.containsHeaderString(HEADER, COMMA, value -> true), is(false));
    }

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should match a trimmed value among several in one header")
    public void shouldMatchTrimmedValueAmongSeveral(final ContextFactory factory) throws IOException {
        // Given: Several values surrounded by whitespace
        final HeaderLookup context = factory.withHeader("no-cache ,  no-store , private");

        // When / Then: The middle value matches without its whitespace
        assertThat(context.containsHeaderString(HEADER, COMMA, "no-store"::equals), is(true));
    }

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should treat the separator as a regular expression")
    public void shouldTreatSeparatorAsRegex(final ContextFactory factory) throws IOException {
        // Given: Values with mixed separators
        final HeaderLookup context = factory.withHeader("no-cache;no-store|private");

        // When / Then: The regex splits on both
        assertThat(context.containsHeaderString(HEADER, "[;|]", "no-store"::equals), is(true));
    }

    @ParameterizedTest
    @MethodSource("contexts")
    @DisplayName("Should test the whole trimmed value when the separator is null")
    public void shouldTestWholeValueWhenSeparatorIsNull(final ContextFactory factory) throws IOException {
        // Given: Several values
        final HeaderLookup context = factory.withHeader(" no-cache,no-store ");

        // When / Then: The value is not split
        assertThat(context.containsHeaderString(HEADER, null, "no-store"::equals), is(false));
        assertThat(context.containsHeaderString(HEADER, null, "no-cache,no-store"::equals), is(true));
    }

    static Stream<Named<ContextFactory>> contexts() {
        return Stream.of(
            Named.of("request", ContainsHeaderStringTest::requestContext),
            Named.of("response", ContainsHeaderStringTest::responseContext)
        );
    }

    private static HeaderLookup requestContext(final String headerValue) throws IOException {
        final ContainerRequestContext delegate = mock(ContainerRequestContext.class);
        when(delegate.getHeaderString(HEADER)).thenReturn(headerValue);
        return new CachingRequestContext(delegate)::containsHeaderString;
    }

    private static HeaderLookup responseContext(final String headerValue) {
        final ContainerResponseContext delegate = mock(ContainerResponseContext.class);
        when(delegate.getHeaderString(HEADER)).thenReturn(headerValue);
        return new CachingResponseContext(delegate)::containsHeaderString;
    }

    /** Creates a context whose delegate returns the given header value. */
    @FunctionalInterface
    interface ContextFactory {

        HeaderLookup withHeader(String headerValue) throws IOException;
    }


    /** The method under test. */
    @FunctionalInterface
    interface HeaderLookup {

        boolean containsHeaderString(String name, String valueSeparatorRegex, Predicate<String> valuePredicate);
    }
}
