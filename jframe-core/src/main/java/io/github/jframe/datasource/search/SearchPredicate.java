package io.github.jframe.datasource.search;

import java.io.Serializable;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Builds the predicate of a custom search filter; captured values must be serialisable.
 */
@FunctionalInterface
public interface SearchPredicate extends Serializable {

    /**
     * Creates the predicate.
     *
     * @param root    the query root
     * @param query   the criteria query
     * @param builder the criteria builder
     * @return the predicate, or {@code null} for no filter
     */
    Predicate toPredicate(Root<?> root, CriteriaQuery<?> query, CriteriaBuilder builder);
}
