# jframe-core — Shared Library

Framework-agnostic infrastructure shared by Spring and Quarkus adapter modules. Pulled in transitively — you never need to depend on it directly.

## Exception hierarchy

```
RuntimeException
└── JFrameException (base)
    ├── HttpException (+ ApiStatus, + errorCode, + errorReason)
    │   ├── BadRequestException           (400)
    │   ├── ResourceNotFoundException     (404)
    │   ├── RateLimitExceededException    (429, + limit/remaining/resetDate)
    │   ├── SearchCriteriumException      (400, in datasource pkg)
    │   ├── InvalidSortException          (400, + rejectedField, + sortableFields)
    │   ├── InvalidSearchException        (400, + rejectedField, + rejectedValue, + searchableFields; keeps parse cause)
    │   └── InvalidPageException          (400, + rejectedParameter, + rejectedValue)
    ├── ValidationException (+ ValidationResult)
    └── DecryptionException             (thrown by EncryptionKeyRing)

IllegalArgumentException
└── InvalidFieldValueException           (+ rejectedValue truncated to 100 chars — thrown by field types, not HTTP)
```

### ApiError interface

Three methods every error code must provide:

```java
public interface ApiError {
    String getErrorCode();   // e.g. "USER_001"
    String getReason();      // e.g. "User not found"
    ApiStatus getHttpStatus();
}
```

Define application-specific error codes by implementing `ApiError`:

```java
public enum UserErrors implements ApiError {
    USER_NOT_FOUND("USER_001", "User does not exist", ApiStatus.NOT_FOUND),
    USER_DISABLED("USER_002", "User account is disabled", ApiStatus.FORBIDDEN);

    private final String errorCode;
    private final String reason;
    private final ApiStatus httpStatus;
    // constructor + getters
}

// Throw it
throw new HttpException(UserErrors.USER_NOT_FOUND);
throw new HttpException(UserErrors.USER_NOT_FOUND, cause);
```

### JFrameErrorCode enum

Built-in `ApiError` constants for common cases:

```java
public enum JFrameErrorCode implements ApiError {
    BAD_REQUEST(ApiStatus.BAD_REQUEST),
    UNAUTHORIZED(ApiStatus.UNAUTHORIZED),
    FORBIDDEN(ApiStatus.FORBIDDEN),
    NOT_FOUND(ApiStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(ApiStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE(ApiStatus.NOT_ACCEPTABLE),
    UNSUPPORTED_MEDIA_TYPE(ApiStatus.UNSUPPORTED_MEDIA_TYPE),
    RATE_LIMIT_EXCEEDED("RATE_LIMIT_EXCEEDED", "Rate limit exceeded", ApiStatus.TOO_MANY_REQUESTS),
    VALIDATION_ERROR("VALIDATION_ERROR", "Validation failed", ApiStatus.BAD_REQUEST),
    INTERNAL_SERVER_ERROR("INTERNAL_SERVER_ERROR", "Internal server error", ApiStatus.INTERNAL_SERVER_ERROR),
    HTTP_ERROR("HTTP_ERROR", "HTTP error", ApiStatus.BAD_REQUEST),
    INVALID_SORT("INVALID_SORT", "Invalid sort field or direction", ApiStatus.BAD_REQUEST),
    INVALID_SEARCH("INVALID_SEARCH", "Invalid search field or value", ApiStatus.BAD_REQUEST),
    INVALID_PAGE("INVALID_PAGE", "Invalid page number or size", ApiStatus.BAD_REQUEST);
}
```

**Status-derived codes** (BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, METHOD_NOT_ALLOWED, NOT_ACCEPTABLE, UNSUPPORTED_MEDIA_TYPE): error code = status name, reason = HTTP reason phrase. Use `JFrameErrorCode.forStatus(int)` to look up the code for a given HTTP status; returns empty when the status has no status-derived code.

**Custom codes** (RATE_LIMIT_EXCEEDED, VALIDATION_ERROR, etc.): explicit error code and reason.

### HttpException constructors

```java
new HttpException(ApiError apiError)
new HttpException(ApiError apiError, Throwable cause)
```

Subclass constructors are no-arg or cause-only — the error code and HTTP status are fixed per class:

```java
new BadRequestException()
new BadRequestException(Throwable cause)

new ResourceNotFoundException()
new ResourceNotFoundException(Throwable cause)

new RateLimitExceededException(int limit, int remaining, OffsetDateTime resetDate)
```

`retryAfterSeconds(Instant now)` returns the `Retry-After` value: whole seconds, rounded up, at least 1; empty without a reset date.

### ApiStatus enum

Framework-independent HTTP status of an `ApiError`, in `io.github.jframe.exception`:

```java
ApiStatus.NOT_FOUND.getStatusCode();     // 404
ApiStatus.NOT_FOUND.getReasonPhrase();   // "Not Found"
ApiStatus.fromStatusCode(429);           // Optional[TOO_MANY_REQUESTS], empty when unknown
```

### ErrorResponseResource fields

RFC 9457 Problem Details body with jFrame extension members. Serialised as `application/problem+json`.

| Field | Type | Description |
|-------|------|-------------|
| `type` | String | Stable URI unique per error code (omitted unless `jframe.exception.type-base-uri` is configured; when configured, built from base URI + percent-encoded error code) |
| `title` | String | HTTP reason phrase (e.g. "Not Found") or family label (e.g. "Server Error") for non-standard codes |
| `status` | int | HTTP status code |
| `detail` | String | Human-readable error message |
| `instance` | String | Full request path as seen by client, including servlet context path / application root path |
| `errorCode` | String | Error code from `ApiError.getErrorCode()` (extension member) |
| `txId` | String | Transaction ID (extension member, nullable) |
| `traceId` | String | OpenTelemetry trace ID (extension member, nullable) |
| `spanId` | String | OpenTelemetry span ID (extension member, nullable) |
| `errors` | Array | Validation errors (extension member, nullable) |
| `limit` | Integer | Rate limit (extension member, nullable) |
| `remaining` | Integer | Remaining requests (extension member, nullable) |
| `resetDate` | String | Rate limit reset time ISO-8601 (extension member, nullable) |
| `sortableFields` | Array | Available sort fields (extension member, always present, `[]` when empty) |
| `searchableFields` | Array | Available search fields (extension member, nullable) |
| `rejectedParameter` | String | Rejected page parameter name (extension member, nullable) |
| `rejectedValue` | int | Rejected page parameter value (extension member, nullable) |

Absent fields are omitted from the JSON (never sent as `null`).

## Validation API

Fluent, composable validation with short-circuit evaluation.

### Basic validation

```java
Validator<CreateUserRequest> validator = (obj, result) -> {
    result.rejectField("email", obj.getEmail())
        .whenNull()
        .orWhen(e -> !e.contains("@"), "invalid_email");

    result.rejectField("age", obj.getAge())
        .whenNull()
        .orWhen(a -> a < 18, "too_young")
        .orWhen(a -> a > 120, "invalid_age");
};

// Option 1: check manually
ValidationResult result = validator.validate(request);
if (result.hasErrors()) { /* handle */ }

// Option 2: throw on failure
validator.validateAndThrow(request);  // throws ValidationException

// Option 3: throw from a result you filled yourself, e.g. in a validator with extra arguments
result.throwIfInvalid();  // throws ValidationException if it has errors
```

### Null or blank values

`whenNullOrBlank(code)` rejects `null` or blank text; other types are only checked for `null`.

```java
result.rejectField("name", name).whenNullOrBlank("name_required");
```

### Predicate conditions

```java
result.rejectValueIf(email, e -> e == null || e.isBlank(), "email_required");
result.rejectValueIf(age, a -> a < 18, "too_young");
```

A predicate receives `null` as is, so guard values that can be `null`. To use a Hamcrest matcher, declare Hamcrest yourself and pass `matcher::matches`.

### Nested validation

```java
result.pushNestedPath("address");
result.rejectField("street", address.getStreet()).whenNull();
result.rejectField("city", address.getCity()).whenNull();
result.popNestedPath();
// Errors: "address.street", "address.city"
```

## Search specification framework

Framework-agnostic JPA Criteria API query builder.

### SearchSpecification interface

```java
public interface SearchSpecification<T> {
    Predicate toPredicate(Root<T> root, CriteriaQuery<?> query, CriteriaBuilder cb);

    default SearchSpecification<T> and(SearchSpecification<T> other) { ... }
    default SearchSpecification<T> or(SearchSpecification<T> other) { ... }
}
```

### Field types

All classes in `io.github.jframe.datasource.search.fields` are `final`.

| Type | Class | SQL |
|------|-------|-----|
| Exact text | `TextField` | `= ?` |
| Fuzzy text | `FuzzyTextField` | `LOWER(col) LIKE LOWER(%?%) ESCAPE '\'` |
| Multi text | `MultiTextField` | `IN (...)` |
| Multi fuzzy | `MultiFuzzyField` | `LIKE %?% ESCAPE '\' AND/OR LIKE %?% ESCAPE '\'` |
| Multi-column fuzzy | `MultiColumnFuzzyField` | `col1 LIKE %?% ESCAPE '\' OR col2 LIKE %?% ESCAPE '\'` |
| Numeric | `NumericField` | `= ?` |
| Boolean | `BooleanField` | `= ?` |
| Date | `DateField` | `>= ? AND/OR <= ?` |
| Enum | `EnumField` | `= ?` |
| Multi enum | `MultiEnumField` | `IN (...)` |
| UUID | `UuidField` | `= ?` |
| Decimal | `DecimalField` | `= ?` |
| Custom | `CustomField` | Defined by the filter |

`TextField`, `EnumField`, `NumericField`, `UuidField` and `DecimalField` support inverse (`!` prefix): not equal or null.

> **Warning:** dotted paths over to-many relations may give duplicate rows and wrong total counts.

> **Fuzzy escaping (since 1.7.0):** `%`, `_`, and `\` in user-supplied terms are escaped before the `LIKE` predicate, so they match literally. Lowercasing uses `Locale.ROOT`.

> **Strict since 1.7.0:** Field types throw `InvalidFieldValueException` for unparseable values. `toSearchCriteria()` catches these and re-throws as `InvalidSearchException` (400). Unknown field names are also rejected. Blank `NUMERIC`, `UUID` and `DECIMAL` values are rejected.

### Search metadata base

`AbstractSearchMetaData` (`io.github.jframe.datasource.search.model`) is the framework-agnostic base for field registration and search criteria resolution. `AbstractSortSearchMetaData` (Spring) and `AbstractPanacheSearchMetaData` (Quarkus) extend it — consumer API is unchanged.

### Pagination models

**Input:**
```java
SearchInput status = new SearchInput();
status.setFieldName("status");
status.setTextValue("ACTIVE");

SearchInput name = new SearchInput();
name.setFieldName("name");
name.setTextValue("john");

SortablePageInput input = new SortablePageInput();
input.setPageNumber(0);
input.setPageSize(20);
input.setSortOrder(List.of(new SortableColumn("name", "ASC")));
input.setSearchInputs(List.of(
    status,   // SearchInput with fieldName "status", textValue "ACTIVE"
    name      // SearchInput with fieldName "name", textValue "john"
));
```

**Output:**
```java
PageResource<UserDto> page = ...;
page.getTotalElements();  // 142
page.getTotalPages();     // 8
page.getPageSize();       // 20
page.getPageNumber();     // 0
page.getContent();        // List<UserDto> — never null, empty list when no results
page.getAppliedSort();    // AppliedSort or null (omitted from JSON when null)
```

`AppliedSort` fields: `field` (String), `direction` ("ASC"/"DESC"), `isDefault` (boolean — `true` when the server's `defaultSort()` was applied, not the client's choice).

> **Null-safety:** `PageResource.content` is always initialized to an empty list. `PageResource.appliedSort` is `null` unless explicitly set via the `SpringPageAdapter` / `QuarkusPageAdapter` overload.

## Request context (ThreadLocal)

```java
// Set (typically by framework filters)
RequestId.set(UUID.randomUUID());
TransactionId.set(UUID.randomUUID());

// Read (anywhere in the request thread)
String reqId = RequestId.get();   // UUID string or null
String txId = TransactionId.get();

// Cleanup (typically in finally block)
RequestId.remove();
TransactionId.remove();
```

Both use `InheritableThreadLocal` — child threads inherit the parent's values.

## Request-scoped cache

`RequestScopedCache<K, V>` (`io.github.jframe.cache`) caches entities for one request. Extend it and implement `getId(V)`.

Declare the scope on your subclass:

| Framework | Annotations |
|-----------|-------------|
| Spring | `@Component` and `@RequestScope` |
| Quarkus | `@RequestScoped` |

```java
@Component
@RequestScope
public class UserCache extends RequestScopedCache<UUID, User> {
    @Override
    protected UUID getId(User user) {
        return user.getId();
    }
}
```

Methods: `put`, `putAll`, `get`, `getOrLoad`, `getAll`, `getAllOrLoad`, `contains`, `size`, `remove` and `clear`.

## ECS/MDC logging

### Tag MDC fields

```java
import static io.github.jframe.logging.ecs.EcsFieldNames.*;

EcsFields.tag(REQUEST_ID, requestId);
EcsFields.tag(TX_ID, transactionId);
EcsFields.clear();  // removes ALL MDC fields
```

### Auto-closeable tagging

```java
try (var fields = EcsFields.tagCloseable(REQUEST_ID, reqId)
        .and(TX_ID, txId)) {
    // MDC populated within this scope
}
// MDC fields automatically removed
```

### Available MDC fields

`REQUEST_ID` (`request.id`), `TX_ID` (`transaction.id`), `TX_TYPE`, `TX_REQUEST_METHOD`, `TX_RESPONSE_SIZE`, `CALL_ID`, `TRACE_ID` (`trace.id`), `SPAN_ID` (`span.id`), `USER_NAME` (`user.name`), `HTTP_STATUS` (`http.response.status_code`), and 30+ more.

## Log masking

`HttpHeaderMasker` always masks these headers: `Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie`, `X-Api-Key`, `Api-Key`, `X-Auth-Token`, `X-Access-Token`, `Private-Token`, `X-CSRF-Token`, `X-XSRF-Token`, `X-Amz-Security-Token`. Add project-specific headers to `jframe.logging.fields-to-mask`.

`HttpUriMasker` removes user info and replaces sensitive query values, including empty ones, with `***`:

```java
HttpUriMasker.mask(uri, passwordMasker);           // whole URI
HttpUriMasker.maskQuery(rawQuery, passwordMasker); // percent-encoded query
HttpUriMasker.maskText(text, passwordMasker);      // URLs inside free text
```

Sensitive parameters are the configured fields to mask and well-known names such as `access_token`, `api_key`, `signature` and `x-amz-signature`. URL fragments are not masked. `maskText` masks only `scheme://` URLs, not relative URLs or secrets in paths.

## Outbound address guard

`OutboundAddressGuard` (`io.github.jframe.security`) refuses hosts that resolve to internal or reserved addresses. Use it when users can supply URLs that your server fetches. It is opt-in and needs no Spring.

```java
OutboundAddressGuard guard = OutboundAddressGuard.create();   // optionally pass allowed CIDR ranges

InetAddress[] addresses = InetAddress.getAllByName(host);     // resolve once
guard.verify(host, addresses);                                // throws OutboundAddressRefusedException
// connect to these addresses, not to the host name
```

A second lookup, such as connecting by host name, defeats the check. Verify every redirect target too.

**Limits:** calls through a proxy, or through a NAT64 gateway using your organisation's own prefix, are not protected. Schemes and ports are not restricted.

- **Refused by default:** internal, reserved and cloud metadata addresses, IPv4 and IPv6. This includes Azure's `168.63.129.16` and IPv6 outside `2000::/3`.
- **Embedded IPv4** (mapped, compatible, `64:ff9b::/96`, 6to4, Teredo) is judged, and allowed, by its IPv4 address. Such a public address passes even outside `2000::/3`.
- **Allowed ranges** are CIDR, without host bits set; an invalid range makes `create` throw `IllegalArgumentException`. Allow `127.0.0.1/32` and `::1/128` separately.
- One refused address refuses the whole host. So does an empty address list.
- `OutboundAddressRefusedException` extends `UnknownHostException`. Its message names the host, not the resolved address.

With Spring, see [Guarding outbound addresses](spring-otlp.md#guarding-outbound-addresses).

## Encryption key ring

`EncryptionKeyRing` (`io.github.jframe.security`) encrypts text stored in a database and lets you rotate keys without losing old data. It is immutable, thread-safe and needs no Spring.

```java
EncryptionKeyRing keyRing = EncryptionKeyRing.builder("k2", currentKey) // encrypts new values
    .olderKey("k1", olderKey)                                           // decrypts only
    .legacyKey(legacyKey)                                               // decrypts values without a key id
    .build();

String stored = keyRing.encrypt("secret"); // k2:<Base64>
String text = keyRing.decrypt(stored);
```

**Limits:** a value is not tied to its row or column, so anyone with database write access can copy it elsewhere and it still decrypts. Text length is visible. Rotate well before 2^32 encryptions with one key. `null` is not accepted. `encrypt` throws `IllegalArgumentException` for text with an unpaired surrogate (invalid Unicode).

- **Stored format:** `<keyId>:<Base64 of 12-byte nonce + ciphertext + 16-byte tag>`, AES-GCM with the key id authenticated.
- **Column size:** `keyId length + 1 + 4 × ⌈(n + 28) / 3⌉` characters, where `n` is the text length in UTF-8 bytes. A 2-character key id and 100 ASCII characters need 175.
- **Keys** are 16, 24 or 32 random bytes, not passwords. Key ids are 1 to 32 letters, digits, `_` or `-`, and unique within the ring.
- **Legacy key:** reads values without a key id, stored as Base64 of 12-byte nonce, ciphertext and 16-byte tag (AES-GCM, no additional authenticated data). Remove it once everything is re-encrypted.
- **Errors:** failed decryption throws `DecryptionException`, whose message never includes the value, key id or key material; invalid configuration (bad or reused key id, bad key, second legacy key) throws `IllegalArgumentException` while the ring is built.
- **Your responsibility:** JFrame does not load or store keys, does not re-encrypt in bulk and ships no JPA converter.

### Rotating keys

1. With several instances, first deploy the new key everywhere as an older key, so that every instance can read values written with it.
2. Make the new key current and keep the previous one as an older key.
3. Re-encrypt stored values: `keyRing.encrypt(keyRing.decrypt(value))`.
4. Remove the older key.

### JPA converter example

The key ring must be injectable into converters, as with Spring Boot's Hibernate setup.

```java
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {
    private final EncryptionKeyRing keyRing;
    public EncryptedStringConverter(EncryptionKeyRing keyRing) { this.keyRing = keyRing; }

    public String convertToDatabaseColumn(String text) {
        return text == null ? null : keyRing.encrypt(text);
    }
    public String convertToEntityAttribute(String stored) {
        return stored == null ? null : keyRing.decrypt(stored);
    }
}
```

## Utilities

### Amount normalization

`AmountUtils.normalizeAmount(BigDecimal)` — null-safe `BigDecimal` normalization guaranteeing a minimum scale of two while preserving any greater scale.

### JSON processing

```java
String json = ObjectMappers.toJson(object);
User user = ObjectMappers.fromJson(json, User.class);
List<User> users = ObjectMappers.fromJson(json, new TypeReference<>() {});
```

### Model conversion

```java
public class UserConverter extends AbstractModelConverter<UserEntity, UserDto> {
    public UserConverter() {
        super(UserDto.class, DefaultNullListConversionStrategies.returnEmptyList(UserDto.class));
    }

    @Override
    public void convert(UserEntity source, UserDto target) {
        target.setName(source.getName());
    }
}
```

### Constants

```java
Constants.Headers.TX_ID_HEADER;       // "x-transaction-id"
Constants.Headers.REQ_ID_HEADER;      // "x-request-id"
```

For trace propagation, use the W3C `traceparent` header.
