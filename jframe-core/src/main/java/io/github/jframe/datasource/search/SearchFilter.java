package io.github.jframe.datasource.search;

import io.github.jframe.datasource.search.model.input.SearchInput;

import java.io.Serializable;

/**
 * Custom filter for a search field.
 */
@FunctionalInterface
public interface SearchFilter extends Serializable {

    /**
     * Parses the input into a predicate builder.
     *
     * @param input the search input
     * @return the predicate builder, never {@code null}
     * @throws io.github.jframe.datasource.search.fields.InvalidFieldValueException when the value is malformed
     */
    SearchPredicate parse(SearchInput input);
}
