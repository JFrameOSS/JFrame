package io.github.jframe.datasource.search.model;

import io.github.jframe.datasource.search.model.input.SortableColumn;
import io.github.jframe.datasource.search.model.resource.AppliedSort;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Framework-agnostic result of {@link AbstractSearchMetaData#resolveCore}.
 */
@Getter
@RequiredArgsConstructor
public final class ResolvedSortCore {

    private final List<SortableColumn> columns;
    private final AppliedSort appliedSort;
    private final boolean virtual;
    private final int pageNumber;
    private final int pageSize;
}
