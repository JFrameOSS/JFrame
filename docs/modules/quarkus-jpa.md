# jframe-quarkus-jpa

Panache-based search repository, specification builder, page mapping, and SQL query logging for Quarkus with Hibernate ORM.

## SQL query logging

`DatasourceProxyProducer` wraps your Agroal `DataSource` with a logging proxy. SQL is logged at `DEBUG` level.

```
DEBUG [net.ttddyy.dsproxy.listener.logging.SLF4JQueryLoggingListener]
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

    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<OrganizationMembership> organizations = new ArrayList<>();
}
```

### 2. Search metadata

Extend `AbstractPanacheSearchMetaData` to map frontend field names to entity paths and search types:

```java
@ApplicationScoped
public class UserSearchMetaData extends AbstractPanacheSearchMetaData {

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

Extend `PanacheSearchRepository<T>` and provide the entity class and `EntityManager`:

```java
@ApplicationScoped
public class UserRepository extends PanacheSearchRepository<User> {

    @Inject
    EntityManager em;

    @Override
    protected Class<User> entityClass() {
        return User.class;
    }

    @Override
    protected EntityManager entityManager() {
        return em;
    }
}
```

`PanacheSearchRepository` provides `searchPage(spec, pageNumber, pageSize, sort)` which builds JPA Criteria queries, executes a data query + count query, and returns `PageResource<T>`.

### 4. Service

Use the convenience methods on `AbstractPanacheSearchMetaData` to build the specification in one step:

```java
@ApplicationScoped
public class UserService {

    @Inject
    UserRepository userRepository;

    @Inject
    UserSearchMetaData userMetaData;

    public PageResource<User> searchUsers(SortablePageInput input) {
        PanacheSearchSpecification<User> spec = userMetaData.toSearchSpecification(input);
        PanacheResolvedSort resolved = userMetaData.resolveSort(input);
        return userRepository.searchPage(spec, resolved.getPage().index, resolved.getPage().size, resolved.getSort());
    }
}
```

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

Extend `QuarkusPageMapper<Entity, DTO>` for entity→DTO page conversion:

```java
@ApplicationScoped
public class UserDetailsMapper extends QuarkusPageMapper<User, UserDetailsResponse> {

    @Override
    protected UserDetailsResponse mapItem(User user) {
        UserDetailsResponse dto = new UserDetailsResponse();
        dto.setId(user.getId());
        dto.setEmail(user.getEmail());
        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setEnabled(user.isEnabled());
        dto.setRole(user.getRole());
        return dto;
    }
}
```

Call `mapper.map(content, totalElements, totalPages, pageSize, pageNumber)`.

### 7. REST resource

```java
@Path("/api/admin/users")
@ApplicationScoped
public class AdminUserResource {

    @Inject UserService userService;
    @Inject UserDetailsMapper userDetailsMapper;

    @POST
    @Path("/search")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public PageResource<UserDetailsResponse> searchUsers(SortablePageInput input) {
        PageResource<User> page = userService.searchUsers(input);
        return userDetailsMapper.map(
            page.getContent(),
            page.getTotalElements(),
            page.getTotalPages(),
            page.getPageSize(),
            page.getPageNumber()
        );
    }
}
```

---

## Convenience methods on `AbstractPanacheSearchMetaData`

| Method | Returns | Description |
|--------|---------|-------------|
| `resolveSort(SortablePageInput)` | `PanacheResolvedSort` | **Preferred.** Validates sort and page (throws `InvalidSortException` / `InvalidPageException`), applies `defaultSort()` when empty, appends the tiebreaker to a non-empty sort. Returns `PanacheResolvedSort` with page, sort, `AppliedSort`, columns, and virtual flag. |
| `toSort(List<SortableColumn>)` | `Sort` | Strict: unknown field or invalid direction → `InvalidSortException`. Returns `Sort.empty()` for null/empty input. |
| `toSearchSpecification(SortablePageInput)` | `PanacheSearchSpecification<T>` | Builds a specification from the input's search criteria. |
| `toSearchCriteria(List<SearchInput>)` | `List<SearchCriterium>` | Converts search inputs to criteria. Returns empty list for null/empty input. Throws `InvalidSearchException` (400) for unknown field names or invalid values. |
| `getSearchableFields()` | `List<String>` | Returns the registered searchable field names (included in `InvalidSearchException` response). |
| `getDefaultPageSize()` | `int` | Returns `20`. Override in subclass to change the default. Applied when `pageSize <= 0`. |
| `getAllowedSortFields()` | `List<String>` | Returns sortable fields plus virtual fields. |
| `rejectAnySort(List<SortableColumn>)` | `void` (static) | Throws `InvalidSortException` if the list is non-empty. |

### Overriding page size defaults

```java
@ApplicationScoped
public class UserSearchMetaData extends AbstractPanacheSearchMetaData {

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
| `MULTI_NUMERIC` | — | ✅ (parsed as integers) | — | — | — |
| `NUMERIC_RANGE` | — | — | — | ✅ (both nullable) | — |
| `NULL_CHECK` | ✅ (`true` = not null, `false` = null) | — | — | — | — |
| `UUID` | ✅ (full 36 characters) | — | — | — | — |
| `DECIMAL` | ✅ (plain notation) | — | — | — | — |
| `CUSTOM` | Read by the filter | Read by the filter | Read by the filter | Read by the filter | Read by the filter |
| `DATE` | — | — | ✅ | — | — |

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

Same types as Spring — see [Search types reference](./spring-jpa.md#search-types-reference), including [Custom filters](./spring-jpa.md#custom-filters) and [Skipping filters](#skipping-filters).

> **Warning:** dotted paths over to-many relations may give duplicate rows and wrong total counts.

### Skipping filters

Malformed values are rejected by default. To skip the filter instead, call these after `addField` (unregistered fields throw `IllegalArgumentException`):

```java
ignoreMalformed("id", "amount"); // malformed value
ignoreBlank("name");             // no value in the input
```

One bad entry in a list skips the whole filter.

> **Warning:** skipping a filter widens the results. Never use these on fields that restrict access.

## Sort adapter

`PanacheSortAdapter` converts `List<SortableColumn>` to Panache `Sort`:

```java
Sort sort = PanacheSortAdapter.toSort(input.getSortOrder());
```

This is handled automatically by `AbstractPanacheSearchMetaData.toSort()` — you only need `PanacheSortAdapter` for custom queries outside the search framework.

> **Strict:** `AbstractPanacheSearchMetaData.toSort()` returns `Sort.empty()` for null/empty input. Unknown fields or invalid directions throw `InvalidSortException` (400). Prefer `resolveSort()` for full sort resolution including tiebreaker, page validation, and `AppliedSort`.

## Sort behaviour

`PanacheSearchRepository.searchPage` applies the same ordering rules as Spring:

- **String columns** are sorted case-insensitively via `lower()`.
- **Nulls** sort last on every column, including the tiebreaker.
- **Dotted nested paths** (e.g. `"tenant.name"`) are resolved via LEFT joins.

> **`searchPage` paging validation:** rejects negative `pageNumber` and offsets beyond `Integer.MAX_VALUE` with `InvalidPageException`.
