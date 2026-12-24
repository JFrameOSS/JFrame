package io.github.jframe.datasource.search;

import io.github.jframe.datasource.search.model.AbstractSortSearchMetaData;
import io.github.jframe.datasource.search.model.BaseSearchSpecification;
import io.github.jframe.datasource.search.model.SearchCriterium;
import io.github.jframe.datasource.search.model.input.SearchInput;
import io.github.jframe.datasource.search.model.input.SortablePageInput;
import io.github.support.UnitTest;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.springframework.data.jpa.domain.Specification;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JpaSearchSpecification} in jframe-spring-jpa.
 *
 * <p>Verifies that the Spring JPA {@link JpaSearchSpecification} correctly extends
 * {@link BaseSearchSpecification}, implements Spring Data's {@link Specification},
 * and delegates predicate construction to the base class.
 */
@DisplayName("Spring JPA - JpaSearchSpecification")
public class JpaSearchSpecificationTest extends UnitTest {

    @Mock
    private Root<Object> root;

    @Mock
    private CriteriaQuery<?> criteriaQuery;

    @Mock
    private CriteriaBuilder criteriaBuilder;

    @Mock
    private Predicate predicate;

    @Mock
    private Predicate notPredicate;

    @Mock
    private Predicate nullPredicate;

    @Mock
    private Predicate inversePredicate;

    @Mock
    private Predicate combinedPredicate;

    @Mock
    private Path<Object> path;

    // -------------------------------------------------------------------------
    // Factory helpers
    // -------------------------------------------------------------------------

    private static JpaSearchSpecification<Object> aSpecWithEmptyCriteria() {
        return new JpaSearchSpecification<>(Collections.emptyList());
    }

    private static JpaSearchSpecification<Object> aSpecWithNullCriteria() {
        return new JpaSearchSpecification<>(null);
    }

    // -------------------------------------------------------------------------
    // Constructor
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should create instance with empty criteria list")
    public void shouldCreateInstanceWithEmptyCriteriaList() {
        // Given: An empty criteria list

        // When: Creating a JpaSearchSpecification with empty criteria
        final JpaSearchSpecification<Object> spec = new JpaSearchSpecification<>(Collections.emptyList());

        // Then: Instance should be created successfully
        assertThat(spec, is(notNullValue()));
    }

    @Test
    @DisplayName("Should create instance with null criteria list")
    public void shouldCreateInstanceWithNullCriteriaList() {
        // Given: A null criteria list

        // When: Creating a JpaSearchSpecification with null criteria
        final JpaSearchSpecification<Object> spec = new JpaSearchSpecification<>(null);

        // Then: Instance should be created successfully
        assertThat(spec, is(notNullValue()));
    }

    @Test
    @DisplayName("Should create instance with non-empty criteria list")
    public void shouldCreateInstanceWithNonEmptyCriteriaList() {
        // Given: A criteria list with one element
        final List<SearchCriterium> criteria = Collections.singletonList(new SearchCriterium());

        // When: Creating a JpaSearchSpecification
        final JpaSearchSpecification<Object> spec = new JpaSearchSpecification<>(criteria);

        // Then: Instance should be created successfully
        assertThat(spec, is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // Interface and class hierarchy
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should implement Spring Data Specification interface")
    public void shouldImplementSpringDataSpecificationInterface() {
        // Given: A JpaSearchSpecification instance
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();

        // When: Checking the type hierarchy

        // Then: Must be an instance of Spring Data's Specification
        assertThat(spec, is(instanceOf(Specification.class)));
    }

    @Test
    @DisplayName("Should extend BaseSearchSpecification")
    public void shouldExtendBaseSearchSpecification() {
        // Given: A JpaSearchSpecification instance
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();

        // When: Checking the type hierarchy

        // Then: Must be an instance of BaseSearchSpecification
        assertThat(spec, is(instanceOf(BaseSearchSpecification.class)));
    }

    @Test
    @DisplayName("Should implement core SearchSpecification interface via inheritance")
    public void shouldImplementCoreSearchSpecificationInterfaceViaInheritance() {
        // Given: A JpaSearchSpecification instance
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();

        // When: Checking the type hierarchy

        // Then: Must be assignable to the core SearchSpecification interface
        assertThat(spec, is(instanceOf(SearchSpecification.class)));
    }

    @Test
    @DisplayName("Should be assignable where Specification is expected")
    public void shouldBeAssignableWhereSpecificationIsExpected() {
        // Given: A JpaSearchSpecification
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();

        // When: Assigning to a Specification reference
        final Specification<Object> springSpec = spec;

        // Then: Assignment succeeds and reference is not null
        assertThat(springSpec, is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // toPredicate delegation
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should return predicate when toPredicate is called with empty criteria")
    public void shouldReturnPredicateWhenToPredicateIsCalledWithEmptyCriteria() {
        // Given: A spec with empty criteria and a mocked conjunction predicate
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();
        when(criteriaBuilder.conjunction()).thenReturn(predicate);

        // When: Calling toPredicate
        final Predicate result = spec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: A predicate is returned (from base class logic for empty criteria)
        assertThat(result, is(notNullValue()));
    }

    @Test
    @DisplayName("Should delegate toPredicate to base class logic")
    public void shouldDelegateToPredicateToBaseClassLogic() {
        // Given: A spec with empty criteria
        final JpaSearchSpecification<Object> spec = aSpecWithEmptyCriteria();
        when(criteriaBuilder.conjunction()).thenReturn(predicate);

        // When: Calling toPredicate via the Spring Specification reference
        final Specification<Object> springSpec = spec;
        final Predicate result = springSpec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: The predicate is produced by base class delegation
        assertThat(result, is(notNullValue()));
    }

    @Test
    @DisplayName("Should return predicate when toPredicate is called with null criteria")
    public void shouldReturnPredicateWhenToPredicateIsCalledWithNullCriteria() {
        // Given: A spec constructed with null criteria
        final JpaSearchSpecification<Object> spec = aSpecWithNullCriteria();
        when(criteriaBuilder.conjunction()).thenReturn(predicate);

        // When: Calling toPredicate
        final Predicate result = spec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: A predicate is returned without throwing
        assertThat(result, is(notNullValue()));
    }

    // -------------------------------------------------------------------------
    // UUID, decimal and custom filters
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @MethodSource("equalityValues")
    @DisplayName("Should match on equality when value is a UUID or decimal")
    public void shouldMatchOnEqualityWhenValueIsUuidOrDecimal(final String field, final String text, final Object expected) {
        // Given: A search on a typed field
        final Specification<Object> spec = aSpecFor(field, text);
        when(root.get(field)).thenReturn(path);
        when(criteriaBuilder.equal(path, expected)).thenReturn(predicate);
        when(criteriaBuilder.and(predicate)).thenReturn(combinedPredicate);

        // When: Calling toPredicate
        final Predicate result = spec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: The typed value is compared
        assertThat(result, is(sameInstance(combinedPredicate)));
    }

    @ParameterizedTest
    @MethodSource("equalityValues")
    @DisplayName("Should match not equal or null when UUID or decimal is prefixed with an exclamation mark")
    public void shouldMatchNotEqualOrNullWhenValueIsInverse(final String field, final String text, final Object expected) {
        // Given: An inverted search on a typed field
        final Specification<Object> spec = aSpecFor(field, "!" + text);
        when(root.get(field)).thenReturn(path);
        when(criteriaBuilder.equal(path, expected)).thenReturn(predicate);
        when(criteriaBuilder.not(predicate)).thenReturn(notPredicate);
        when(criteriaBuilder.isNull(path)).thenReturn(nullPredicate);
        when(criteriaBuilder.or(notPredicate, nullPredicate)).thenReturn(inversePredicate);
        when(criteriaBuilder.and(inversePredicate)).thenReturn(combinedPredicate);

        // When: Calling toPredicate
        final Predicate result = spec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: Rows with another value or no value match
        assertThat(result, is(sameInstance(combinedPredicate)));
    }

    @Test
    @DisplayName("Should apply custom filter with the search input value")
    public void shouldApplyCustomFilterWithSearchInputValue() {
        // Given: A search on a field with its own filter
        final Specification<Object> spec = aSpecFor("category", "books");
        when(root.get("name")).thenReturn(path);
        when(criteriaBuilder.equal(path, "books")).thenReturn(predicate);
        when(criteriaBuilder.and(predicate)).thenReturn(combinedPredicate);

        // When: Calling toPredicate
        final Predicate result = spec.toPredicate(root, criteriaQuery, criteriaBuilder);

        // Then: The predicate of the custom filter is used
        assertThat(result, is(sameInstance(combinedPredicate)));
    }

    private static Stream<Arguments> equalityValues() {
        final String uuid = "123e4567-e89b-12d3-a456-426614174000";
        return Stream.of(
            Arguments.of("id", uuid, UUID.fromString(uuid)),
            Arguments.of("price", "-12.5", new BigDecimal("-12.5"))
        );
    }

    private static Specification<Object> aSpecFor(final String field, final String text) {
        final SearchInput searchInput = new SearchInput();
        searchInput.setFieldName(field);
        searchInput.setTextValue(text);
        final SortablePageInput input = new SortablePageInput();
        input.setSearchInputs(List.of(searchInput));
        return new TestMetaData().toSearchSpecification(input);
    }

    private static final class TestMetaData extends AbstractSortSearchMetaData {

        private TestMetaData() {
            addField("id", "id", SearchType.UUID, false);
            addField("price", "price", SearchType.DECIMAL, false);
            addField("category", "category", input -> {
                final String name = input.getTextValue();
                return (from, query, builder) -> builder.equal(from.get("name"), name);
            }, false);
        }
    }
}
