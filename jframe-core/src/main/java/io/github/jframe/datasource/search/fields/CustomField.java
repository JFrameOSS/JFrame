package io.github.jframe.datasource.search.fields;

import io.github.jframe.datasource.search.SearchPredicate;
import io.github.jframe.datasource.search.SearchType;
import io.github.jframe.datasource.search.model.SearchCriterium;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;

/**
 * Indicates the search criterium is a field with its own filter.
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
public final class CustomField extends SearchCriterium {

    @Serial
    private static final long serialVersionUID = 2968137450912746618L;

    private SearchPredicate searchPredicate;

    /**
     * default constructor.
     *
     * @param columnName      connected database column name.
     * @param searchPredicate builds the filter.
     */
    public CustomField(final String columnName, final SearchPredicate searchPredicate) {
        super(columnName, SearchType.CUSTOM);
        this.searchPredicate = searchPredicate;
    }
}
