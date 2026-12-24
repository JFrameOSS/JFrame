# jframe-spring-jpa

JPA search specifications, paginated queries, and SQL query logging for Spring Data JPA.

## SQL query logging

`DatasourceProxyConfiguration` automatically wraps every `DataSource` bean with a logging proxy. All executed SQL appears at `DEBUG` level — no configuration needed. Opt out with `jframe.datasource.proxy.enabled=false`.

```
DEBUG n.t.d.l.l.SLF4JQueryLoggingListener —
    select u.id, u.name, u.email
    from users u
    where u.status = ?
```

---

## Paginated search — end-to-end

The search framework converts a single JSON request into a type-safe JPA Criteria API query with sorting, pagination, and filtering. This section walks through every layer.

### 1. Entity

Implement the `PageableItem` marker interface:

```java
@Entity
@Table(name = "\"user\"")
public class User implements PageableItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    @Column(name = "first_name")
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    private boolean enabled;

    @Enumerated(EnumType.STRING)
    private Role role;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<OrganizationMembership> organizations = new ArrayList<>();
}
```

### 2. Search metadata

Extend `AbstractSortSearchMetaData` to map frontend field names to entity paths and search types:

```java
@Component
public class UserSearchMetaData extends AbstractSortSearchMetaData {

    public UserSearchMetaData() {
        // addField(frontendName, entityPath, searchType, sortable)
        addField("email",     "email",     SearchType.TEXT,       true);
        addField("enabled",   "enabled",   SearchType.BOOLEAN,    true);
        addField("role",      "role",      SearchType.MULTI_ENUM, Role.class, true);
        addField("createdAt", "createdAt", SearchType.DATE,       true);

        // Numeric field — supports JPA path traversal for joins
        addField("organization", "organizations.organization.id",
            SearchType.NUMERIC, true);

        // Multi-column fuzzy — one search term across multiple columns
        addField("search",
            List.of("email", "firstName", "lastName"),
            SearchType.MULTI_COLUMN_FUZZY, true);
    }
}
```

> **Entity paths** follow JPA Criteria API conventions. `organizations.organization.id` traverses `User.organizations → OrganizationMembership.organization → Organization.id`.

### 3. Repository

Your Spring Data JPA repository must extend **both** `JpaRepository` and `JpaSpecificationExecutor`:

```java
@Repository
public interface UserRepository extends JpaRepository<User, Long>,
                                        JpaSpecificationExecutor<User> {

    // Override findAll to eagerly fetch associations and avoid N+1 queries
    @Override
    @EntityGraph(attributePaths = "organizations.organization")
    Page<User> findAll(Specification<User> spec, Pageable pageable);
}
```

### 4. Service

Use the convenience methods on `AbstractSortSearchMetaData` to build the pageable and specification in one step:

```java
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserSearchMetaData userMetaData;

    public Page<User> searchUsers(SortablePageInput input) {
        Pageable pageable = userMetaData.toPageable(input);
        JpaSearchSpecification<User> spec = userMetaData.toSearchSpecification(input);
        return userRepository.findAll(spec, pageable);
    }
}
```

**Alternative:** Extend `PagedSearchingService` to skip the manual wiring:

```java
@Service
@RequiredArgsConstructor
public class UserService extends PagedSearchingService {

    private final UserRepository userRepository;
    private final UserSearchMetaData userMetaData;

    public Page<User> searchUsers(SortablePageInput input) {
        return searchPage(input, userMetaData, userRepository);
    }
}
```

> **Since 1.7.0:** Both `searchPage` overloads call `metaData.resolveSort(input)` internally. Sort validation, default sort, and tiebreaker all apply automatically.

**Scoped queries** — restrict results to a tenant, organization, or parent entity:

```java
public Page<User> searchUsersInOrganization(SortablePageInput input, Long orgId) {
    Pageable pageable = userMetaData.toPageable(input);
    Specification<User> spec =
        userMetaData.toSearchSpecification(input, "organizations.organization.id", orgId);
    return userRepository.findAll(spec, pageable);
}
```

`toSearchSpecification(input, fieldPath, scopeValue)` ANDs an equality predicate on `fieldPath` with the base search spec. Dot-separated paths (e.g. `"tenant.id"`) are traversed automatically.

### 5. Response DTO

Implement `PageableItemResource`:

```java
@Data
@NoArgsConstructor
public class UserDetailsResponse implements PageableItemResource {
    private Long id;
    private String email;
    private String firstName;
    private String lastName;
    private boolean enabled;
    private Role role;
    private ZonedDateTime createdAt;
}
```

### 6. Page mapper

Extend `PageMapper<DTO, Entity>` and use MapStruct for the entity→DTO conversion:

```java
@Mapper(config = SharedMapperConfig.class, uses = DateTimeMapper.class)
public abstract class UserDetailsMapper extends PageMapper<UserDetailsResponse, User> {

    @Override
    public abstract UserDetailsResponse toResourceObject(User user);
}
```

`PageMapper.toPageResource(Page<User>)` iterates the page content, calls `toResourceObject` for each entity, and returns `PageResource<UserDetailsResponse>`.

Or use `SpringPageAdapter` directly without a mapper class:

```java
PageResource<UserDto> result = SpringPageAdapter.toPageResource(
    page.map(user -> new UserDto(user.getId(), user.getName()))
);
```

### 7. Controller

```java
@RestController
@RequiredArgsConstructor
public class AdminUserController {

    private final UserService userService;
    private final UserDetailsMapper userDetailsMapper;

    @PostMapping(path = "/api/admin/users/search", consumes = APPLICATION_JSON_VALUE)
    public ResponseEntity<PageResource<UserDetailsResponse>> searchUsers(
            @RequestBody SortablePageInput input) {
        Page<User> page = userService.searchUsers(input);
        return ResponseEntity.ok(userDetailsMapper.toPageResource(page));
    }
}
```

---

## Convenience methods on `AbstractSortSearchMetaData`

| Method | Returns | Description |
|--------|---------|-------------|
| `resolveSort(SortablePageInput)` | `ResolvedSort` | **Preferred.** Validates sort and page (throws `InvalidSortException` / `InvalidPageException`), applies `defaultSort()` when empty, appends the tiebreaker to a non-empty sort, returns `ResolvedSort` with pageable, `AppliedSort`, columns, and virtual flag. |
| `toPageable(SortablePageInput)` | `Pageable` | Delegates to `resolveSort()`. Throws `InvalidSortException` / `InvalidPageException` on invalid input. Falls back to `getDefaultPageSize()` when page size ≤ 0. |
| `toSort(List<SortableColumn>)` | `Sort` | Strict: unknown field or invalid direction → `InvalidSortException`. Returns `Sort.unsorted()` for null/empty input, without a tiebreaker. |
| `toSearchSpecification(SortablePageInput)` | `JpaSearchSpecification<T>` | Builds a specification from the input's search criteria. |
| `toSearchSpecification(SortablePageInput, String, Object)` | `Specification<T>` | Same as above, ANDed with an equality predicate on the given field path. Supports nested paths (`"tenant.id"`). |
| `getDefaultPageSize()` | `int` | Returns `20`. Override in subclass to change the default. Applied when `pageSize <= 0`. |
| `getAllowedSortFields()` | `List<String>` | Returns sortable fields plus virtual fields. |
| `rejectAnySort(List<SortableColumn>)` | `void` (static) | Throws `InvalidSortException` if the list is non-empty. Use on fixed-order endpoints. |
| `toSearchCriteria(List<SearchInput>)` | `List<SearchCriterium>` | Converts search inputs to criteria. Returns empty list for null/empty input. Throws `InvalidSearchException` (400) for unknown field names or invalid values. |
| `getSearchableFields()` | `List<String>` | Returns the registered searchable field names (included in `InvalidSearchException` response). |

### Sort hooks

Override in your subclass to customise sort behaviour:

```java
@Override
protected List<SortableColumn> defaultSort() {
    // Applied when the client sends no sortOrder. Default: empty (unsorted).
    return List.of(new SortableColumn("createdAt", "DESC"));
}

@Override
protected String tiebreakerProperty() {
    // Appended ASC unless already present. Default: "id". Return null to disable.
    return "id";
}

@Override
protected List<SortableColumn> tiebreaker() {
    // Columns appended to every sort, each skipped when already present.
    // Default: [tiebreakerProperty() ASC]. Takes precedence over tiebreakerProperty().
    return List.of(new SortableColumn("createdAt", "DESC"), new SortableColumn("id", "ASC"));
}

@Override
protected Set<String> virtualSortFields() {
    // Fields accepted in sortOrder but with no DB column (consumer handles ordering).
    return Set.of("relevanceScore");
}
```

### Virtual sort expressions

Register a Criteria expression for a sort key that has no mapped column. The key becomes a virtual sort field automatically, even when `virtualSortFields()` is overridden.

```java
public UserSearchMetaData() {
    addField("name", "name", SearchType.TEXT, true);
    addSortExpression("owner", (root, query, cb) -> {
        final Join<User, Owner> owner = root.join("owner", JoinType.LEFT);
        return List.of(owner.get("lastName"), owner.get("firstName"));
    });
}
```

A sort is virtual when **any** requested column is virtual. The `Pageable` is then unsorted and `toSearchSpecification(input)` (and the scoped overload) applies the ordering on the query instead:

- each column in request order — expressions for registered keys, mapped column paths otherwise, virtual keys without an expression are skipped;
- `tiebreaker()` columns last, unless already ordered;
- nulls last; `String` expressions are compared case-insensitively;
- count queries are never ordered.

Always pass the specification from `toSearchSpecification(input)` together with `resolveSort(input).getPageable()`.

### Using `resolveSort()` to expose the sort in the response

```java
ResolvedSort resolved = metaData.resolveSort(input);
Page<User> page = repo.findAll(spec, resolved.getPageable());
PageResource<UserDto> resource = SpringPageAdapter.toPageResource(page, resolved.getAppliedSort());
// resource.getAppliedSort() → { field, direction, defaultApplied }
```

### Overriding page size defaults

```java
@Component
public class UserSearchMetaData extends AbstractSortSearchMetaData {

    @Override
    protected int getDefaultPageSize() {
        return 50;  // instead of 20 — used when pageSize <= 0
    }

    // ... addField() calls
}
```

---

## Frontend request format

The client sends a `SortablePageInput` as JSON:

```json
{
  "pageNumber": 0,
  "pageSize": 20,
  "sortOrder": [
    { "name": "createdAt", "direction": "DESC" }
  ],
  "searchInputs": [
    { "fieldName": "search", "textValue": "john" },
    { "fieldName": "role", "textValueList": ["ADMIN", "MODERATOR"] },
    { "fieldName": "enabled", "textValue": "true" },
    { "fieldName": "createdAt", "fromDateValue": "2025-01-01T00:00:00Z", "toDateValue": "2025-12-31T23:59:59Z" }
  ]
}
```

### SearchInput fields per SearchType

| SearchType | Use `textValue` | Use `textValueList` | Use `fromDateValue` + `toDateValue` | Use `fromNumericValue` + `toNumericValue` | `operator` |
|-----------|:-:|:-:|:-:|:-:|:-:|
| `TEXT` | ✅ | — | — | — | — |
| `FUZZY_TEXT` | ✅ | — | — | — | — |
| `NUMERIC` | ✅ | — | — | — | — |
| `BOOLEAN` | ✅ | — | — | — | — |
| `ENUM` | ✅ | — | — | — | — |
| `MULTI_TEXT` | — | ✅ | — | — | — |
| `MULTI_ENUM` | — | ✅ | — | — | — |
| `MULTI_FUZZY` | — | ✅ | — | — | `AND` / `OR` |
| `MULTI_COLUMN_FUZZY` | ✅ | — | — | — | — |
| `DATE` | — | — | ✅ | — | — |
| `MULTI_NUMERIC` | — | ✅ (parsed as integers) | — | — | — |
| `NUMERIC_RANGE` | — | — | — | ✅ (both nullable) | — |
| `NULL_CHECK` | ✅ (`true` = not null, `false` = null) | — | — | — | — |
| `UUID` | ✅ (full 36 characters) | — | — | — | — |
| `DECIMAL` | ✅ (plain notation) | — | — | — | — |
| `CUSTOM` | Read by the filter | Read by the filter | Read by the filter | Read by the filter | Read by the filter |

### Inverse search

Prefix `textValue` with `!` to negate a `TEXT`, `ENUM`, `NUMERIC`, `UUID` or `DECIMAL` predicate:

```json
{ "fieldName": "role", "textValue": "!DISABLED" }
```

Generates `role != 'DISABLED' OR role IS NULL` instead of `role = 'DISABLED'`.

## Response format

```json
{
  "totalElements": 142,
  "totalPages": 8,
  "pageSize": 20,
  "pageNumber": 0,
  "content": [
    { "id": 1, "email": "john@example.com", "firstName": "John", ... },
    ...
  ]
}
```

---

## Search types reference

| SearchType | SQL equivalent | Typical use |
|-----------|---------------|-------------|
| `TEXT` | `= ?` | Exact match (email, username) |
| `FUZZY_TEXT` | `LOWER(col) LIKE LOWER(%?%) ESCAPE '\'` | Case-insensitive contains; `%`, `_`, `\` matched literally |
| `MULTI_TEXT` | `IN (?, ?, ...)` | Multiple exact values |
| `MULTI_FUZZY` | `LIKE %?% ESCAPE '\' AND/OR LIKE %?% ESCAPE '\'` | Multiple fuzzy terms; `%`, `_`, `\` matched literally |
| `MULTI_COLUMN_FUZZY` | `col1 LIKE %?% ESCAPE '\' OR col2 LIKE %?% ESCAPE '\'` | Global search box; `%`, `_`, `\` matched literally |
| `NUMERIC` | `= ?` | Numeric equality |
| `MULTI_NUMERIC` | `IN (?, ?, ...)` | Multiple numeric values |
| `NUMERIC_RANGE` | `>= ? AND/OR <= ?` | Numeric range (from/to, both nullable) |
| `BOOLEAN` | `= ?` | Boolean flag |
| `NULL_CHECK` | `IS NOT NULL` / `IS NULL` | Null check (`true` = not null) |
| `DATE` | `>= ? AND/OR <= ?` | Date range (from/to) |
| `ENUM` | `= ?` | Single enum value |
| `MULTI_ENUM` | `IN (?, ?, ...)` | Multiple enum values |
| `UUID` | `= ?`; with `!`: `!= ? OR IS NULL` | UUID identifiers |
| `DECIMAL` | `= ?`; with `!`: `!= ? OR IS NULL` | Decimal equality (amounts, rates) |
| `CUSTOM` | Defined by your filter | See [Custom filters](#custom-filters) |

`UUID` and `DECIMAL` use `textValue`, support the `!` prefix ("not equal or null") and accept dotted join paths. `UUID` needs the full 36 characters. `DECIMAL` is plain notation: optional sign, digits on both sides of any decimal point, no exponent.

> **Warning:** dotted paths over to-many relations may give duplicate rows and wrong total counts.

### Custom filters

`addField(field, column, filter, sortable)` registers a field with its own `SearchFilter` (`SearchType.CUSTOM`). The column is used for sorting only.

```java
addField("name", "lastName", input -> {
    final String value = input.getTextValue();
    if (value == null || value.isBlank()) {
        throw new InvalidFieldValueException("Missing name", value);
    }
    return (root, query, builder) -> builder.or(
        builder.equal(root.get("firstName"), value),
        builder.equal(root.get("lastName"), value));
}, true);
```

- Throw `InvalidFieldValueException` for malformed values.
- `parse` never returns `null`.
- When `toPredicate` returns `null`, the filter is skipped, which widens the results.
- Values captured by the predicate must be serialisable.
- Registering `SearchType.CUSTOM` without a `SearchFilter` throws `IllegalArgumentException`.
- A field registered without a filter or search type, `addField(field, column, sortable)`, is still silently ignored.

### Skipping filters

Malformed values are rejected by default. To skip the filter instead, call these after `addField` (unregistered fields throw `IllegalArgumentException`):

```java
ignoreMalformed("id", "amount"); // malformed value
ignoreBlank("name");             // no value in the input
```

One bad entry in a list skips the whole filter.

> **Warning:** skipping a filter widens the results. Never use these on fields that restrict access.
