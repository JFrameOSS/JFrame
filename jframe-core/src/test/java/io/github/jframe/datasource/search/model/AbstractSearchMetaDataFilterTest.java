package io.github.jframe.datasource.search.model;

import io.github.jframe.datasource.search.SearchFilter;
import io.github.jframe.datasource.search.SearchPredicate;
import io.github.jframe.datasource.search.SearchType;
import io.github.jframe.datasource.search.fields.InvalidFieldValueException;
import io.github.jframe.datasource.search.model.input.SearchInput;
import io.github.jframe.exception.search.InvalidSearchException;
import io.github.support.UnitTest;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.arrayContaining;
import static org.hamcrest.Matchers.arrayContainingInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Unit Test - AbstractSearchMetaData filters")
class AbstractSearchMetaDataFilterTest extends UnitTest {

    private static final String UUID_TEXT = "123e4567-e89b-12d3-a456-426614174000";
    private static final int AGE = 25;

    @Mock
    private Root<Object> root;
    @Mock
    private CriteriaQuery<?> query;
    @Mock
    private CriteriaBuilder cb;
    @Mock
    private Path<Object> path;
    @Mock
    private Path<Object> agePath;
    @Mock
    private Join<Object, Object> join;
    @Mock
    private Predicate predicate;
    @Mock
    private Predicate notPredicate;
    @Mock
    private Predicate nullPredicate;
    @Mock
    private Predicate inversePredicate;
    @Mock
    private Predicate agePredicate;
    @Mock
    private SearchFilter searchFilter;
    @Mock
    private SearchPredicate searchPredicate;

    @Override
    @BeforeEach
    public void setUp() {
        lenient().when(root.get("age")).thenReturn(agePath);
        lenient().when(cb.equal(agePath, AGE)).thenReturn(agePredicate);
        lenient().when(cb.not(predicate)).thenReturn(notPredicate);
        lenient().when(cb.isNull(path)).thenReturn(nullPredicate);
        lenient().when(cb.or(notPredicate, nullPredicate)).thenReturn(inversePredicate);
        lenient().when(searchFilter.parse(anInput("category", "books"))).thenReturn(searchPredicate);
        lenient().when(searchFilter.parse(anInput("category", "bogus")))
            .thenThrow(new InvalidFieldValueException("Unknown category", "bogus"));
    }

    @Test
    @DisplayName("Should combine custom filter with other filters using AND")
    void shouldCombineCustomFilterWithOtherFiltersUsingAnd() {
        // Given: A custom filter producing a predicate
        when(searchPredicate.toPredicate(root, query, cb)).thenReturn(predicate);

        // When: Searching on the custom field and a regular field
        final Predicate[] filters = applyFilters(aMetaData(), anInput("category", "books"), anAgeInput());

        // Then: Both predicates are combined
        assertThat(filters, is(arrayContainingInAnyOrder(predicate, agePredicate)));
    }

    @Test
    @DisplayName("Should not resolve registered column when applying custom filter")
    void shouldNotResolveRegisteredColumnWhenApplyingCustomFilter() {
        // Given: A custom filter on a joined column that does not use the root itself
        when(searchPredicate.toPredicate(root, query, cb)).thenReturn(predicate);

        // When: Searching on the custom field
        final Predicate[] filters = applyFilters(aMetaData(), anInput("category", "books"));

        // Then: The filter applies without any join or path
        assertThat(filters, is(arrayContaining(predicate)));
        verifyNoInteractions(root);
    }

    @Test
    @DisplayName("Should add no filter when custom filter produces a null predicate")
    void shouldAddNoFilterWhenCustomFilterProducesNullPredicate() {
        // Given: A custom filter producing no predicate
        when(searchPredicate.toPredicate(root, query, cb)).thenReturn(null);

        // When: Searching on the custom field and a regular field
        final Predicate[] filters = applyFilters(aMetaData(), anInput("category", "books"), anAgeInput());

        // Then: Only the regular filter applies
        assertThat(filters, is(arrayContaining(agePredicate)));
    }

    @Test
    @DisplayName("Should still apply custom filter after serialisation")
    void shouldStillApplyCustomFilterAfterSerialisation() {
        // Given: A criterium of a custom filter that captures its input value
        final TestMetaData metaData = new TestMetaData(input -> {
            final String name = input.getTextValue();
            return (from, criteriaQuery, builder) -> builder.equal(from.get("name"), name);
        });
        final SearchCriterium criterium = metaData.toSearchCriteria(List.of(anInput("category", "books"))).getFirst();
        when(root.get("name")).thenReturn(path);
        when(cb.equal(path, "books")).thenReturn(predicate);

        // When: Applying the criterium after a serialisation round trip
        final Predicate[] filters = applyFilters(List.of(SerializationUtils.roundtrip(criterium)));

        // Then: The filter still applies
        assertThat(filters, is(arrayContaining(predicate)));
    }

    @Test
    @DisplayName("Should add no filter when custom field is registered without a filter")
    void shouldAddNoFilterWhenCustomFieldIsRegisteredWithoutFilter() {
        // Given: Metadata with a custom field without a filter
        final TestMetaData metaData = aMetaData();

        // When: Searching on that field
        final List<SearchCriterium> criteria = metaData.toSearchCriteria(List.of(anInput("legacy", "value")));

        // Then: It is silently ignored
        assertThat(criteria, hasSize(0));
    }

    @ParameterizedTest
    @ValueSource(
        booleans = {
            true,
            false
        }
    )
    @DisplayName("Should reject registration when search type is custom but no filter is given")
    void shouldRejectRegistrationWhenSearchTypeIsCustomButNoFilterIsGiven(final boolean isCustomSearch) {
        // Given: Metadata without the field
        final TestMetaData metaData = aMetaData();

        // When: Registering a custom field without a filter
        final IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> metaData.addField("tag", "tag", SearchType.CUSTOM, true)
        );
        final IllegalArgumentException coreException = assertThrows(
            IllegalArgumentException.class,
            () -> metaData.addField("tag", List.of("tag"), SearchType.CUSTOM, true, isCustomSearch)
        );

        // Then: The message points to the overload that takes a filter
        assertThat(exception.getMessage(), containsString("addField(field, column, SearchFilter, sortable)"));
        assertThat(coreException.getMessage(), is(equalTo(exception.getMessage())));

        // And: Nothing is registered
        assertThat(metaData.getSearchTypes(), not(hasKey("tag")));
        assertThat(metaData.getSearchableFields(), not(hasItem("tag")));
        assertThat(metaData.getSortableFields(), not(hasItem("tag")));
    }

    @Test
    @DisplayName("Should reject unregistered field and list custom field as searchable")
    void shouldRejectUnregisteredFieldAndListCustomFieldAsSearchable() {
        // Given: An input for an unregistered field
        final List<SearchInput> inputs = List.of(anInput("unknown", "value"));

        // When: Converting the input
        final InvalidSearchException exception = assertThrows(
            InvalidSearchException.class,
            () -> aMetaData().toSearchCriteria(inputs)
        );

        // Then: The field is rejected
        assertThat(exception.getRejectedField(), is(equalTo("unknown")));
        assertThat(exception.getRejectedValue(), is(nullValue()));
        assertThat(exception.getSearchableFields(), hasItem("category"));
    }

    @ParameterizedTest
    @MethodSource("equalityValues")
    @DisplayName("Should match on equality when value is a valid UUID or decimal")
    void shouldMatchOnEqualityWhenValueIsValid(final String field, final String text, final Object expected) {
        // Given: A column path for the field
        when(root.get(field)).thenReturn(path);
        when(cb.equal(path, expected)).thenReturn(predicate);

        // When: Searching on the field
        final Predicate[] filters = applyFilters(aMetaData(), anInput(field, text));

        // Then: The typed value is compared
        assertThat(filters, is(arrayContaining(predicate)));
    }

    @ParameterizedTest
    @MethodSource("equalityValues")
    @DisplayName("Should match not equal or null when value is prefixed with an exclamation mark")
    void shouldMatchNotEqualOrNullWhenValueIsInverse(final String field, final String text, final Object expected) {
        // Given: A column path for the field
        when(root.get(field)).thenReturn(path);
        when(cb.equal(path, expected)).thenReturn(predicate);

        // When: Searching on the inverted value
        final Predicate[] filters = applyFilters(aMetaData(), anInput(field, "!" + text));

        // Then: Rows with another value or no value match
        assertThat(filters, is(arrayContaining(inversePredicate)));
    }

    @ParameterizedTest
    @MethodSource("joinedEqualityValues")
    @DisplayName("Should match on joined column when column path is dotted")
    void shouldMatchOnJoinedColumnWhenColumnPathIsDotted(final String field, final String text, final Object expected) {
        // Given: A joined column
        when(root.join("owner", JoinType.LEFT)).thenReturn(join);
        when(join.get("value")).thenReturn(path);
        when(cb.equal(path, expected)).thenReturn(predicate);

        // When: Searching on the field
        final Predicate[] filters = applyFilters(aMetaData(), anInput(field, text));

        // Then: The joined column is compared
        assertThat(filters, is(arrayContaining(predicate)));
    }

    @ParameterizedTest
    @MethodSource("malformedInputs")
    @DisplayName("Should reject malformed value by default")
    void shouldRejectMalformedValueByDefault(final SearchInput input, final String rejectedValue) {
        // Given: Metadata without ignore options
        final TestMetaData metaData = aMetaData();

        // When: Converting the malformed input
        final InvalidSearchException exception = assertThrows(
            InvalidSearchException.class,
            () -> metaData.toSearchCriteria(List.of(input))
        );

        // Then: The field and value are named
        assertThat(exception.getRejectedField(), is(equalTo(input.getFieldName())));
        assertThat(exception.getRejectedValue(), is(equalTo(rejectedValue)));
    }

    @ParameterizedTest
    @MethodSource("malformedInputs")
    @DisplayName("Should skip only the malformed field when it ignores malformed values")
    void shouldSkipOnlyMalformedFieldWhenIgnoringMalformed(final SearchInput input) {
        // Given: Metadata where the field ignores malformed values
        final TestMetaData metaData = aMetaData();
        metaData.ignoreMalformed(input.getFieldName());

        // When: Searching on the malformed field and a valid field
        final Predicate[] filters = applyFilters(metaData, input, anAgeInput());

        // Then: Only the valid filter applies
        assertThat(filters, is(arrayContaining(agePredicate)));
    }

    @Test
    @DisplayName("Should still reject malformed value when only other fields ignore them")
    void shouldStillRejectMalformedValueWhenOnlyOtherFieldsIgnoreThem() {
        // Given: Metadata where other fields ignore malformed values
        final TestMetaData metaData = aMetaData();
        metaData.ignoreMalformed("id", "status");

        // When: Converting a malformed value for a field without the option
        final InvalidSearchException exception = assertThrows(
            InvalidSearchException.class,
            () -> metaData.toSearchCriteria(List.of(anInput("id", "bogus"), anInput("price", "bogus")))
        );

        // Then: That field is rejected
        assertThat(exception.getRejectedField(), is(equalTo("price")));
    }

    @ParameterizedTest
    @MethodSource("blankInputs")
    @DisplayName("Should skip only the blank field when it ignores blank values")
    void shouldSkipOnlyBlankFieldWhenIgnoringBlank(final SearchInput input) {
        // Given: Metadata where the field ignores blank values
        final TestMetaData metaData = aMetaData();
        metaData.ignoreBlank(input.getFieldName());

        // When: Searching on the blank field and a valid field
        final Predicate[] filters = applyFilters(metaData, input, anAgeInput());

        // Then: Only the valid filter applies
        assertThat(filters, is(arrayContaining(agePredicate)));
    }

    @ParameterizedTest
    @MethodSource("singleValueInputs")
    @DisplayName("Should keep filter when field ignores blank values but input carries one value")
    void shouldKeepFilterWhenIgnoringBlankAndInputCarriesOneValue(final SearchInput input) {
        // Given: Metadata where the field ignores blank values
        final TestMetaData metaData = aMetaData();
        metaData.ignoreBlank(input.getFieldName());

        // When: Converting an input with a single value
        final List<SearchCriterium> criteria = metaData.toSearchCriteria(List.of(input));

        // Then: The filter is kept
        assertThat(criteria, hasSize(1));
    }

    @Test
    @DisplayName("Should still reject malformed value when field only ignores blank values")
    void shouldStillRejectMalformedValueWhenFieldOnlyIgnoresBlank() {
        // Given: Metadata where the field ignores blank values only
        final TestMetaData metaData = aMetaData();
        metaData.ignoreBlank("id");

        // When & Then: A malformed value is rejected
        assertThrows(InvalidSearchException.class, () -> metaData.toSearchCriteria(List.of(anInput("id", "bogus"))));
    }

    @Test
    @DisplayName("Should filter on zero when integer is blank and blank values are not ignored")
    void shouldFilterOnZeroWhenIntegerIsBlankAndNotIgnored() {
        // Given: Metadata without ignore options
        when(cb.equal(agePath, 0)).thenReturn(predicate);

        // When: Searching on a blank integer
        final Predicate[] filters = applyFilters(aMetaData(), anInput("age", " "));

        // Then: The filter compares with zero
        assertThat(filters, is(arrayContaining(predicate)));
    }

    @Test
    @DisplayName("Should fail when ignore option is set on an unregistered field")
    void shouldFailWhenIgnoreOptionIsSetOnUnregisteredField() {
        // Given: Metadata without the field
        final TestMetaData metaData = aMetaData();

        // When & Then: Both options reject the unregistered field
        assertThrows(IllegalArgumentException.class, () -> metaData.ignoreMalformed("id", "unknown"));
        assertThrows(IllegalArgumentException.class, () -> metaData.ignoreBlank("id", "unknown"));
    }

    private static Stream<Arguments> equalityValues() {
        return Stream.of(
            Arguments.of("id", UUID_TEXT, UUID.fromString(UUID_TEXT)),
            Arguments.of("price", "-12.5", new BigDecimal("-12.5"))
        );
    }

    private static Stream<Arguments> joinedEqualityValues() {
        return Stream.of(
            Arguments.of("ownerId", UUID_TEXT, UUID.fromString(UUID_TEXT)),
            Arguments.of("ownerBalance", "12.5", new BigDecimal("12.5"))
        );
    }

    private static Stream<Arguments> malformedInputs() {
        return Stream.of(
            Arguments.of(anInput("id", "!bogus"), "!bogus"),
            Arguments.of(anInput("id", "1-1-1-1-1"), "1-1-1-1-1"),
            Arguments.of(anInput("id", "123e456-7e89b-12d3-a456-426614174000"), "123e456-7e89b-12d3-a456-426614174000"),
            Arguments.of(anInput("id", null), null),
            Arguments.of(anInput("id", " "), " "),
            Arguments.of(anInput("price", "!bogus"), "!bogus"),
            Arguments.of(anInput("price", "1e999999999"), "1e999999999"),
            Arguments.of(anInput("price", null), null),
            Arguments.of(anInput("price", " "), " "),
            Arguments.of(anInput("status", "BOGUS"), "BOGUS"),
            Arguments.of(aListInput("statuses", List.of("ACTIVE", "BOGUS")), "BOGUS"),
            Arguments.of(anInput("category", "bogus"), "bogus")
        );
    }

    private static Stream<SearchInput> blankInputs() {
        return Stream.of(
            anInput("id", null),
            anInput("price", ""),
            anInput("category", " "),
            aListInput("statuses", null),
            aListInput("statuses", List.of()),
            aListInput("statuses", Arrays.asList("", " ", null)),
            anInput("createdAt", null),
            anInput("score", null)
        );
    }

    private static Stream<SearchInput> singleValueInputs() {
        final SearchInput fromDate = anInput("createdAt", null);
        fromDate.setFromDateValue("2026-01-01T00:00:00");
        final SearchInput toDate = anInput("createdAt", null);
        toDate.setToDateValue("2026-01-01T00:00:00");
        final SearchInput fromNumber = anInput("score", null);
        fromNumber.setFromNumericValue(0);
        final SearchInput toNumber = anInput("score", null);
        toNumber.setToNumericValue(0);
        return Stream.of(
            anInput("status", "ACTIVE"),
            aListInput("statuses", List.of("ACTIVE")),
            fromDate,
            toDate,
            fromNumber,
            toNumber
        );
    }

    private Predicate[] applyFilters(final TestMetaData metaData, final SearchInput... inputs) {
        return applyFilters(metaData.toSearchCriteria(List.of(inputs)));
    }

    /** Builds the predicate and returns the filters that were combined using AND. */
    private Predicate[] applyFilters(final List<SearchCriterium> criteria) {
        new BaseSearchSpecification<>(criteria).toPredicate(root, query, cb);
        final ArgumentCaptor<Predicate[]> captor = ArgumentCaptor.forClass(Predicate[].class);
        verify(cb).and(captor.capture());
        return captor.getValue();
    }

    private TestMetaData aMetaData() {
        return new TestMetaData(searchFilter);
    }

    private static SearchInput anAgeInput() {
        return anInput("age", String.valueOf(AGE));
    }

    private static SearchInput anInput(final String field, final String text) {
        final SearchInput input = new SearchInput();
        input.setFieldName(field);
        input.setTextValue(text);
        return input;
    }

    private static SearchInput aListInput(final String field, final List<String> values) {
        final SearchInput input = anInput(field, null);
        input.setTextValueList(values);
        return input;
    }

    private static final class TestMetaData extends AbstractSearchMetaData {

        private TestMetaData(final SearchFilter categoryFilter) {
            addField("id", "id", SearchType.UUID, false);
            addField("price", "price", SearchType.DECIMAL, false);
            addField("ownerId", "owner.value", SearchType.UUID, false);
            addField("ownerBalance", "owner.value", SearchType.DECIMAL, false);
            addField("status", "status", SearchType.ENUM, Status.class, false);
            addField("statuses", "status", SearchType.MULTI_ENUM, Status.class, false);
            addField("category", "owner.category", categoryFilter, false);
            addField("legacy", "legacy", false);
            addField("age", "age", SearchType.NUMERIC, false);
            addField("createdAt", "createdAt", SearchType.DATE, false);
            addField("score", "score", SearchType.NUMERIC_RANGE, false);
        }
    }


    private enum Status {
        ACTIVE,
        INACTIVE
    }
}
