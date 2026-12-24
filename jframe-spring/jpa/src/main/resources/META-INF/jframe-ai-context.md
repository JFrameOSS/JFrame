# jframe-spring-jpa — AI Context

> Spring Data JPA adapter for jframe. Provides search specification integration, pagination, and SQL query logging.

## Search Specification

`JpaSearchSpecification<T>` extends `BaseSearchSpecification<T>` and implements Spring's `Specification<T>`.

```java
List<SearchCriterium> criteria = metaData.toSearchCriteria(searchInputs);
var spec = new JpaSearchSpecification<User>(criteria);
Page<User> page = repository.findAll(spec, pageable);
```

Composable with `spec.and(otherSpec)` and `spec.or(otherSpec)`.

## Search Metadata

`AbstractSortSearchMetaData` — maps frontend field names to DB columns with `SearchType`.

```java
@Component
public class UserSearchMetaData extends AbstractSortSearchMetaData {
    public UserSearchMetaData() {
        addField("name", "user_name", SearchType.FUZZY_TEXT, true);
        addField("status", "status", SearchType.ENUM, UserStatus.class, true);
        addField("createdDate", "created_at", SearchType.DATE, true);
        addField("quickSearch", List.of("first_name", "last_name"),
                 SearchType.MULTI_COLUMN_FUZZY, false);
        addField("categoryIds", "category_id", SearchType.MULTI_NUMERIC, false);
        addField("score", "score", SearchType.NUMERIC_RANGE, false);
    }
}
```

Custom filters: `addField(field, column, SearchFilter, sortable)`; see the core AI context (never `ignoreMalformed`/`ignoreBlank` access-restricting fields).

**Warning:** dotted paths over to-many relations may give duplicate rows and wrong total counts.

**Methods:**
- `toSearchCriteria(List<SearchInput>)` → `List<SearchCriterium>`
- `toSort(List<SortableColumn>)` → Spring `Sort`
- `toSearchSpecification(input)` → `JpaSearchSpecification`
- `resolveSort(input)` → `ResolvedSort` (`getPageable()`, `getAppliedSort()`); validates page and sort, adds the tiebreaker to a non-empty sort

## Paginated Search Service

`PagedSearchingService` — abstract base for repository search.

```java
@Service
public class UserSearchService extends PagedSearchingService {
    public Page<User> search(SortablePageInput input) {
        return searchPage(input, metadata, repository);
    }
}
```

**Overloads:**
- `searchPage(input, metaData, repository)` — auto-builds spec from input
- `searchPage(input, metaData, spec, repository)` — uses pre-built spec

## Pagination Adapters

- `SpringPageAdapter.toPageResource(Page<T>)` → `PageResource<T>` — converts Spring Page to framework DTO
- `PageMapper<T extends PageableItemResource, S extends PageableItem>` — abstract entity→DTO page mapper

```java
@Component
public class UserMapper extends PageMapper<UserResource, User> {
    @Override
    public UserResource toResourceObject(User source) {
        return new UserResource(source.getId(), source.getName());
    }
}
```

## SQL Query Logging

`DatasourceProxyConfiguration` — `BeanPostProcessor` that auto-wraps all `DataSource` beans with `ProxyDataSource`. Opt out: `jframe.datasource.proxy.enabled=false`.
- Uses `PrettyQueryEntryCreator` (Hibernate FormatStyle: NONE, BASIC, DDL, HIGHLIGHT)
- Logs via `DefaultQueryExecutionListener` (from jframe-core)
- No manual configuration required

## Repository Pattern

No base repository provided. Use standard Spring Data:

```java
public interface UserRepository extends
    JpaRepository<User, Long>,
    JpaSpecificationExecutor<User> {
}
```

Entities must implement `PageableItem` (marker interface from jframe-core).

## Auto-Configuration

Only `DatasourceProxyConfiguration` (SQL logging) is auto-configured. Set up repositories and entities as usual in Spring Boot.
