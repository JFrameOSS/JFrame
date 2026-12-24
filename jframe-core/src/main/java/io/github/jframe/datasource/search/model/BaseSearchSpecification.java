package io.github.jframe.datasource.search.model;

import io.github.jframe.datasource.search.SearchSpecification;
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
 * Builds JPA predicates from {@link SearchCriterium}s; extended by the Spring and Quarkus adapters.
 *
 * @param <T> the entity type
 */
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
     * <p>Returns {@code cb.conjunction()} without criteria, so never {@code null}.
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

        return builder.and(searchPredicates.toArray(Predicate[]::new));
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
        switch (crit.getSearchType()) {
            case NONE -> {
                // no-op
            }
            case DATE -> addDateCriteria(root, cb, predicates, (DateField) crit);
            case NUMERIC -> addEqualCriteria(root, cb, predicates, crit, ((NumericField) crit).getValue());
            case BOOLEAN -> {
                final BooleanField f = (BooleanField) crit;
                predicates.add(cb.equal(getColumnPath(root, f.getColumnName()), f.isValue()));
            }
            case NULL_CHECK -> {
                final NullCheckField f = (NullCheckField) crit;
                final Path<?> path = getColumnPath(root, f.getColumnName());
                predicates.add(f.isValue() ? cb.isNotNull(path) : cb.isNull(path));
            }
            case ENUM -> addEqualCriteria(root, cb, predicates, crit, ((EnumField) crit).getEnum());
            case MULTI_ENUM -> {
                final MultiEnumField f = (MultiEnumField) crit;
                predicates.add(getColumnPath(root, f.getColumnName()).in(f.getEnums()));
            }
            case TEXT -> addEqualCriteria(root, cb, predicates, crit, ((TextField) crit).getValue());
            case MULTI_TEXT -> {
                final MultiTextField f = (MultiTextField) crit;
                predicates.add(getColumnPath(root, f.getColumnName()).in(f.getValues()));
            }
            case MULTI_NUMERIC -> {
                final MultiNumericField f = (MultiNumericField) crit;
                predicates.add(getColumnPath(root, f.getColumnName()).in(f.getValues()));
            }
            case FUZZY_TEXT -> {
                final FuzzyTextField f = (FuzzyTextField) crit;
                predicates.add(likeIgnoreCase(cb, getColumnPath(root, f.getColumnName()), f.getValue()));
            }
            case MULTI_FUZZY -> {
                final MultiFuzzyField f = (MultiFuzzyField) crit;
                final Path<String> path = getColumnPath(root, f.getColumnName());
                final List<Predicate> likes = f.getSearchTerms().stream()
                    .map(term -> likeIgnoreCase(cb, path, term))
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
                final Predicate[] terms = f.getSearchTerms().stream()
                    .map(
                        term -> cb.or(
                            f.getColumnNames().stream()
                                .map(column -> likeIgnoreCase(cb, getColumnPath(root, column), term))
                                .toArray(Predicate[]::new)
                        )
                    )
                    .toArray(Predicate[]::new);
                predicates.add(cb.and(terms));
            }
            case UUID -> addEqualCriteria(root, cb, predicates, crit, ((UuidField) crit).getValue());
            case DECIMAL -> addEqualCriteria(root, cb, predicates, crit, ((DecimalField) crit).getValue());
            case CUSTOM -> {
                final Predicate custom = ((CustomField) crit).getSearchPredicate().toPredicate(root, query, cb);
                if (custom != null) {
                    predicates.add(custom);
                }
            }
        }
    }

    private static Predicate likeIgnoreCase(final CriteriaBuilder cb, final Path<String> path, final String term) {
        return cb.like(cb.lower(path), toLikePattern(term), ESCAPE_CHAR);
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
        }
        return root.get(columnName);
    }

    private void addEqualCriteria(final Root<T> root, final CriteriaBuilder cb, final List<Predicate> predicates,
        final SearchCriterium crit, final Object value) {
        final Path<?> path = getColumnPath(root, crit.getColumnName());
        final Predicate equal = cb.equal(path, value);
        predicates.add(crit.isInverse() ? cb.or(cb.not(equal), cb.isNull(path)) : equal);
    }

    private void addNumericRangeCriteria(final Root<T> root, final CriteriaBuilder cb, final List<Predicate> predicates,
        final NumericRangeField f) {
        final Path<Integer> columnPath = getColumnPath(root, f.getColumnName());
        addRangeCriteria(cb, predicates, columnPath, f.getFromValue(), f.getToValue());
    }

    private void addDateCriteria(final Root<T> root, final CriteriaBuilder cb, final List<Predicate> predicates, final DateField date) {
        final Path<LocalDateTime> columnPath = getColumnPath(root, date.getColumnName());
        addRangeCriteria(cb, predicates, columnPath, date.getFromDate(), date.getToDate());
    }

    private static <Y extends Comparable<? super Y>> void addRangeCriteria(final CriteriaBuilder cb, final List<Predicate> predicates,
        final Path<Y> path, final Y from, final Y to) {
        if (from != null) {
            predicates.add(cb.greaterThanOrEqualTo(path, from));
        }
        if (to != null) {
            predicates.add(cb.lessThanOrEqualTo(path, to));
        }
    }
}
