package io.github.jframe.datasource.search.model;

import io.github.jframe.datasource.search.SearchSpecification;
import io.github.jframe.datasource.search.SearchType;
import io.github.jframe.datasource.search.fields.BooleanField;
import io.github.jframe.datasource.search.fields.CustomField;
import io.github.jframe.datasource.search.fields.DateField;
import io.github.jframe.datasource.search.fields.DecimalField;
import io.github.jframe.datasource.search.fields.EnumField;
import io.github.jframe.datasource.search.fields.FuzzyTextField;
import io.github.jframe.datasource.search.fields.MultiColumnFuzzyField;
import io.github.jframe.datasource.search.fields.MultiEnumField;
import io.github.jframe.datasource.search.fields.MultiFuzzyField;
import io.github.jframe.datasource.search.fields.MultiNumericField;
import io.github.jframe.datasource.search.fields.MultiTextField;
import io.github.jframe.datasource.search.fields.NullCheckField;
import io.github.jframe.datasource.search.fields.NumericField;
import io.github.jframe.datasource.search.fields.NumericRangeField;
import io.github.jframe.datasource.search.fields.TextField;
import io.github.jframe.datasource.search.fields.UuidField;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.jspecify.annotations.NonNull;

import static io.github.jframe.util.constants.Constants.Characters.PERCENTAGE;

/**
 * Framework-agnostic base class for building JPA search predicates from a list of {@link SearchCriterium}.
 *
 * <p>This class implements the predicate-building logic without any Spring or Quarkus dependencies,
 * making it reusable across framework-specific subclasses. Framework-specific subclasses (e.g.,
 * {@code JpaSearchSpecification} in {@code jframe-spring-jpa} and {@code PanacheSearchSpecification} in {@code jframe-quarkus-jpa}) extend
 * this class and implement the relevant framework's specification contract.
 *
 * @param <T> the entity type for which this specification can be applied
 */
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings(
    {
        "ClassFanOutComplexity",
        "PMD.CouplingBetweenObjects",
        "PMD.ExcessiveImports"
    }
)
public class BaseSearchSpecification<T> implements SearchSpecification<T> {

    @Serial
    private static final long serialVersionUID = 4048263278292967348L;

    private static final char ESCAPE_CHAR = '\\';

    private final List<SearchCriterium> searchCriteria;

    /**
     * {@inheritDoc}
     *
     * <p>Returns {@code cb.conjunction()} (a tautology predicate) when no criteria are present,
     * ensuring that callers always receive a non-{@code null} predicate.
     *
     * @param root    must not be {@literal null}.
     * @param query   can be {@literal null} to allow overrides that accept {@link jakarta.persistence.criteria.CriteriaDelete} which is an
     *                {@link jakarta.persistence.criteria.AbstractQuery} but no {@link CriteriaQuery}.
     * @param builder must not be {@literal null}.
     * @return a {@link Predicate} that can be used to filter the results of a query based on the provided search criteria.
     */
    @Override
    public Predicate toPredicate(@NonNull final Root<T> root,
        @NonNull final CriteriaQuery<?> query,
        @NonNull final CriteriaBuilder builder) {
        if (searchCriteria == null || searchCriteria.isEmpty()) {
            return builder.conjunction();
        }

        final List<Predicate> searchPredicates = new ArrayList<>();
        for (final SearchCriterium crit : searchCriteria) {
            addPredicates(root, query, builder, searchPredicates, crit);
        }

        return builder.and(searchPredicates.toArray(new Predicate[0]));
    }

    @SuppressWarnings(
        {
            "CyclomaticComplexity",
            "ExecutableStatementCount",
            "PMD.NcssCount"
        }
    )
    private void addPredicates(final Root<T> root, final CriteriaQuery<?> query, final CriteriaBuilder cb,
        final List<Predicate> predicates, final SearchCriterium crit) {
        Path<String> path = null;
        if (crit.getSearchType() != SearchType.MULTI_COLUMN_FUZZY && crit.getSearchType() != SearchType.CUSTOM) {
            path = getColumnPath(root, crit.getColumnName());
        }

        switch (crit.getSearchType()) {
            case NONE -> {
                // no-op
            }
            case DATE -> addDateCriteria(root, cb, predicates, (DateField) crit);
            case NUMERIC -> addEqualCriteria(cb, predicates, path, ((NumericField) crit).getValue(), crit.isInverse());
            case BOOLEAN -> {
                final BooleanField f = (BooleanField) crit;
                predicates.add(cb.equal(path, f.isValue()));
            }
            case NULL_CHECK -> {
                final NullCheckField f = (NullCheckField) crit;
                predicates.add(f.isValue() ? cb.isNotNull(path) : cb.isNull(path));
            }
            case ENUM -> addEqualCriteria(cb, predicates, path, ((EnumField) crit).getEnum(), crit.isInverse());
            case MULTI_ENUM -> {
                final MultiEnumField f = (MultiEnumField) crit;
                predicates.add(path.in(f.getEnums()));
            }
            case TEXT -> addEqualCriteria(cb, predicates, path, ((TextField) crit).getValue(), crit.isInverse());
            case MULTI_TEXT -> {
                final MultiTextField f = (MultiTextField) crit;
                predicates.add(path.in(f.getValues()));
            }
            case MULTI_NUMERIC -> {
                final MultiNumericField f = (MultiNumericField) crit;
                predicates.add(path.in(f.getValues()));
            }
            case FUZZY_TEXT -> {
                final FuzzyTextField f = (FuzzyTextField) crit;
                predicates.add(cb.like(cb.lower(path), toLikePattern(f.getValue()), ESCAPE_CHAR));
            }
            case MULTI_FUZZY -> {
                final MultiFuzzyField f = (MultiFuzzyField) crit;
                final Path<String> finalPath = path;
                final List<Predicate> likes = f.getSearchTerms().stream()
                    .map(term -> cb.like(cb.lower(finalPath), toLikePattern(term), ESCAPE_CHAR))
                    .toList();

                final Predicate combined = switch (f.getOperator()) {
                    case AND -> cb.and(likes.toArray(Predicate[]::new));
                    case OR -> cb.or(likes.toArray(Predicate[]::new));
                };
                predicates.add(combined);
            }
            case NUMERIC_RANGE -> addNumericRangeCriteria(root, cb, predicates, (NumericRangeField) crit);
            case MULTI_COLUMN_FUZZY -> {
                final MultiColumnFuzzyField f = (MultiColumnFuzzyField) crit;
                final List<String> terms = f.getSearchTerms();
                final List<String> columns = f.getColumnNames();

                final List<Predicate> termPredicates = new ArrayList<>();
                for (final String term : terms) {
                    final List<Predicate> columnPredicates = new ArrayList<>();
                    for (final String colName : columns) {
                        final Path<String> colPath = getColumnPath(root, colName);
                        columnPredicates.add(cb.like(cb.lower(colPath), toLikePattern(term), ESCAPE_CHAR));
                    }
                    termPredicates.add(cb.or(columnPredicates.toArray(new Predicate[0])));
                }

                predicates.add(cb.and(termPredicates.toArray(new Predicate[0])));
            }
            case UUID -> addEqualCriteria(cb, predicates, path, ((UuidField) crit).getValue(), crit.isInverse());
            case DECIMAL -> addEqualCriteria(cb, predicates, path, ((DecimalField) crit).getValue(), crit.isInverse());
            case CUSTOM -> {
                final Predicate custom = ((CustomField) crit).getSearchPredicate().toPredicate(root, query, cb);
                if (custom != null) {
                    predicates.add(custom);
                }
            }
        }
    }

    /** Builds a lowercase {@code %term%} LIKE pattern with {@code \\}, {@code %} and {@code _} escaped. */
    private static String toLikePattern(final String term) {
        final String escaped = term.toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
        return PERCENTAGE + escaped + PERCENTAGE;
    }

    /**
     * Method that performs the necessary joins when searching in related entities.
     */
    private <Y> Path<Y> getColumnPath(final Root<T> root, final String columnName) {
        if (columnName.contains(".")) {
            final String[] columnNameParts = columnName.split("\\.");
            Join<Object, Object> joined = root.join(columnNameParts[0], JoinType.LEFT);
            for (int i = 1; i < (columnNameParts.length - 1); i++) {
                joined = joined.join(columnNameParts[i], JoinType.LEFT);
            }
            return joined.get(columnNameParts[columnNameParts.length - 1]);
        } else {
            return root.get(columnName);
        }
    }

    private static void addEqualCriteria(final CriteriaBuilder cb, final List<Predicate> predicates, final Path<?> path,
        final Object value, final boolean inverse) {
        final Predicate equal = cb.equal(path, value);
        predicates.add(inverse ? cb.or(cb.not(equal), cb.isNull(path)) : equal);
    }

    private void addNumericRangeCriteria(final Root<T> root, final CriteriaBuilder cb, final List<Predicate> predicates,
        final NumericRangeField f) {
        final Path<Integer> columnPath = getColumnPath(root, f.getColumnName());
        if (f.getFromValue() != null) {
            predicates.add(cb.greaterThanOrEqualTo(columnPath, f.getFromValue()));
        }
        if (f.getToValue() != null) {
            predicates.add(cb.lessThanOrEqualTo(columnPath, f.getToValue()));
        }
    }

    private void addDateCriteria(final Root<T> root, final CriteriaBuilder cb, final List<Predicate> predicates, final DateField date) {
        final Path<LocalDateTime> columnPath = getColumnPath(root, date.getColumnName());
        if (date.getFromDate() != null) {
            final Predicate predicate = cb.greaterThanOrEqualTo(columnPath, date.getFromDate());
            predicates.add(predicate);
        }
        if (date.getToDate() != null) {
            final Predicate predicate = cb.lessThanOrEqualTo(columnPath, date.getToDate());
            predicates.add(predicate);
        }
    }
}
