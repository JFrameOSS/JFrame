package io.github.jframe.datasource.search;

import io.github.jframe.datasource.search.model.input.SortableColumn;
import io.quarkus.panache.common.Sort;

import java.util.List;

/**
 * Utility class for converting a list of {@link SortableColumn} values to a Panache {@link Sort}.
 *
 * <p>All methods are static; this class cannot be instantiated.
 */
public final class PanacheSortAdapter {

    private static final String DESCENDING = "DESC";

    private PanacheSortAdapter() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Converts a list of {@link SortableColumn} entries to a Panache {@link Sort}.
     *
     * <p>Returns {@code null} when {@code columns} is {@code null}.
     * Returns an empty {@link Sort} when the list is empty.
     * Direction strings are case-insensitive.
     *
     * @param columns the sort columns, may be {@code null}
     * @return the corresponding Panache {@link Sort}, or {@code null} when {@code columns} is {@code null}
     */
    public static Sort toSort(final List<SortableColumn> columns) {
        if (columns == null) {
            return null;
        }
        Sort sort = Sort.empty();
        for (final SortableColumn column : columns) {
            sort = sort.and(column.getName(), toDirection(column.getDirection()));
        }
        return sort;
    }

    private static Sort.Direction toDirection(final String direction) {
        return DESCENDING.equalsIgnoreCase(direction) ? Sort.Direction.Descending : Sort.Direction.Ascending;
    }
}
