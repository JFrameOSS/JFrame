# jframe-core — AI Context

> Framework-agnostic foundation for Java 21 enterprise applications. Shared by Spring Boot and Quarkus adapters.

## Exception Hierarchy

```
RuntimeException
  └─ JFrameException (base)
      ├─ HttpException (+ ApiStatus, + errorCode, + errorReason, + ApiError constructor)
      │   ├─ BadRequestException (400)
      │   ├─ ResourceNotFoundException (404)
      │   ├─ RateLimitExceededException (429, + limit/remaining/resetDate, `retryAfterSeconds(now)`)
      │   ├─ SearchCriteriumException (400)
      │   ├─ InvalidSortException (400, + rejectedField, sortableFields)
      │   ├─ InvalidSearchException (400, + rejectedField, rejectedValue, searchableFields)
      │   └─ InvalidPageException (400, + rejectedParameter, rejectedValue)
      ├─ ValidationException (+ ValidationResult with List<ValidationError>)
      └─ DecryptionException

IllegalArgumentException
  └─ InvalidFieldValueException
```

**Error Response Resources** — DTOs for RFC 9457 Problem Details JSON responses:
- `ErrorResponseResource` — base: type (omitted unless configured), title, status, detail, instance, errorCode, txId, traceId, spanId (extension members)
- `ValidationErrorResponseResource` — adds errors extension (List<ValidationErrorResource> with code + field)
- `ConstraintViolationResponseResource` — for Jakarta Bean Validation
- `RateLimitErrorResponseResource` — adds limit, remaining, resetDate extensions
- `InvalidSortErrorResponseResource` — adds sortableFields extension
- `InvalidSearchErrorResponseResource` — adds searchableFields extension
- `InvalidPageErrorResponseResource` — adds rejectedParameter, rejectedValue extensions
- `ExceptionResponseFactory` — functional interface to create responses from exceptions
- `ProblemDetails` — RFC 9457 helpers (type URI, title from status, media type negotiation)

`ApiStatus.fromStatusCode(int)` returns `Optional<ApiStatus>`; `UNPROCESSABLE_CONTENT` is 422.

## ECS Structured Logging

All logging uses Elastic Common Schema field names via SLF4J MDC.

### Core API

```java
// Interface — implement for custom fields
public interface EcsField {
    String getKey(); // MDC key (e.g., "transaction.id")
}

// Tag fields (sets MDC)
EcsFields.tag(EcsFieldNames.TX_ID, transactionId);
EcsFields.tag(EcsFieldNames.CALL_STATUS, CallResultTypes.SUCCESS);

// Auto-closeable (clears on scope exit)
try (var field = EcsFields.tagCloseable(LOG_TYPE, CALL_START)
        .and(CALL_REQUEST_METHOD, "POST")
        .and(CALL_REQUEST_URI, "/api/users")) {
    log.info("Outbound call started");
} // all 3 fields cleared

// Read/clear
String txId = EcsFields.get(EcsFieldNames.TX_ID);
EcsFields.clear(EcsFieldNames.TX_ID);
EcsFields.clear(); // clear all

// Cross-thread propagation
MdcLogContext ctx = EcsFields.getMdcContext();
executor.submit(() -> {
    EcsFields.populateFromContext(ctx);
    // child thread inherits MDC
});
```

### Key Field Names (EcsFieldNames enum)

| Constant | ECS Key | Usage |
|----------|---------|-------|
| `TX_ID` | `transaction.id` | Transaction correlation |
| `REQUEST_ID` | `request.id` | Request correlation |
| `TRACE_ID` | `trace.id` | OpenTelemetry trace |
| `SPAN_ID` | `span.id` | OpenTelemetry span |
| `TX_REQUEST_METHOD` | `http.request.method` | Inbound HTTP method |
| `TX_REQUEST_URI` | `url.path` | Inbound request path |
| `HTTP_STATUS` | `http.response.status_code` | Response status |
| `REQUEST_DURATION` | `event.duration` | Request duration |
| `LOG_TYPE` | `event.category` | Log entry type |
| `CALL_REQUEST_METHOD` | `http.client.request.method` | Outbound HTTP method |
| `CALL_REQUEST_URI` | `url.full` | Outbound URL |
| `CALL_STATUS` | `event.outcome` | Call result |
| `USER_NAME` | `user.name` | Authenticated user |

### Enums
- `CallResultTypes`: SUCCESS, TIMEOUT, FAILURE
- `LogTypeNames`: START, END, CALL_START, CALL_END, REQUEST_BODY, RESPONSE_BODY, CALL_REQUEST_BODY, CALL_RESPONSE_BODY

## Search Specification Framework

Type-safe, framework-agnostic search criteria system.

### Search Types

| SearchType | Field Class | SQL | Inverse |
|------------|------------|-----|---------|
| `TEXT` | `TextField` | `= value` | `!value` prefix |
| `MULTI_TEXT` | `MultiTextField` | `IN (values)` | No |
| `FUZZY_TEXT` | `FuzzyTextField` | `LIKE %value%` (case-insensitive) | No |
| `MULTI_FUZZY` | `MultiFuzzyField` | Multiple LIKE + AND/OR | No |
| `MULTI_COLUMN_FUZZY` | `MultiColumnFuzzyField` | LIKE across columns | No |
| `ENUM` | `EnumField` | `= enum` | `!value` prefix |
| `MULTI_ENUM` | `MultiEnumField` | `IN (enums)` | No |
| `BOOLEAN` | `BooleanField` | `= true/false` | No |
| `DATE` | `DateField` | `>= from AND/OR <= to` | No |
| `NUMERIC` | `NumericField` | `= number` | `!value` prefix |
| `MULTI_NUMERIC` | `MultiNumericField` | `IN (numbers)` | No |
| `NUMERIC_RANGE` | `NumericRangeField` | `>= from AND/OR <= to` | No |
| `NULL_CHECK` | `NullCheckField` | `IS NOT NULL` (true) / `IS NULL` (false) | No |
| `UUID` | `UuidField` | `= uuid` (full 36 characters) | `!value` prefix (or null) |
| `DECIMAL` | `DecimalField` | `= decimal` (no exponent) | `!value` prefix (or null) |
| `CUSTOM` | `CustomField` | Defined by the `SearchFilter` | Defined by the filter |

UUID and DECIMAL read `textValue` and accept dotted join paths. DECIMAL: optional sign, digits on both sides of any point.

Blank `NUMERIC`, `UUID` and `DECIMAL` values are rejected (400).

**Warning:** dotted paths over to-many relations may give duplicate rows and wrong total counts.

**Custom filters** (in an `AbstractSearchMetaData` subclass; column is for sorting only):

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

- `SearchFilter.parse` never returns `null`. When `SearchPredicate.toPredicate` returns `null`, the filter is skipped, which widens the results. Captured values must be serialisable.
- `SearchType.CUSTOM` without a `SearchFilter` → `IllegalArgumentException` at registration.
- A field registered without a filter or search type, `addField(field, column, sortable)`, is silently ignored.
- Malformed values are rejected by default. `ignoreMalformed(fields...)` / `ignoreBlank(fields...)` skip the filter instead; call after `addField`, else `IllegalArgumentException`. One bad list entry skips the whole filter.
- **Warning:** skipping a filter widens the results. Never use these on fields that restrict access.

### DTOs (REST API)

```java
// Request
SortablePageInput {
    int pageNumber;       // 0-based
    int pageSize;
    List<SortableColumn> sortOrder;   // [{name, direction}]
    List<SearchInput> searchInputs;   // [{fieldName, operator, textValue, textValueList, fromDateValue, toDateValue, fromNumericValue, toNumericValue}]
}

// Response
PageResource<T> {
    long totalElements;
    int totalPages, pageSize, pageNumber;
    List<T> content;
    AppliedSort appliedSort; // {field, direction, defaultApplied}
}
```

### Building Specifications

```java
List<SearchCriterium> criteria = List.of(
    new TextField("status", "ACTIVE"),
    new FuzzyTextField("name", "john"),
    new DateField("created_at", "2024-01-01T00:00:00", null)
);
BaseSearchSpecification<User> spec = new BaseSearchSpecification<>(criteria);
```

## Validation API

```java
Validator<Order> validator = (order, result) -> {
    result.rejectField("amount", order.getAmount())
        .whenNull()
        .orWhen(a -> a.signum() <= 0, "must_be_positive");
    result.rejectValueIf(order.isNotifyEnabled() && order.getEmail() == null, "email", "required");
};

validator.validateAndThrow(order); // throws ValidationException if it has errors

// Or fill a ValidationResult first, then throw
ValidationResult result = validator.validate(order);
result.throwIfInvalid();
```

`whenNullOrBlank(code)` rejects `null` or blank text. Put `whenNull` first in a chain: after a match, later predicates are not called.

## Password Masking

```java
PasswordMasker masker = new PasswordMasker(List.of("password", "secret"));
String safe = masker.maskPasswordsIn(jsonOrUri);
// {"password":"***"} or ?password=***
```

Built-in maskers: `JsonPasswordMasker`, `UriQueryStringPasswordMasker`.

`HttpHeaderMasker` always masks `Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie`, `X-Api-Key`, `Api-Key`, `X-Auth-Token`, `X-Access-Token`, `Private-Token`, `X-CSRF-Token`, `X-XSRF-Token`, `X-Amz-Security-Token`. Add project headers to `jframe.logging.fields-to-mask`.

`HttpUriMasker.mask(URI, PasswordMasker)` / `maskQuery(rawQuery, PasswordMasker)`: removes user info and turns sensitive query values (also empty ones) into `***`. Fragments are not masked. `maskText(text, PasswordMasker)` does the same for `scheme://` URLs in free text (not relative URLs or paths).

## Tracing Utilities

- `OtlpDefaults` — shared defaults: url=`http://localhost:4318`, timeout=`10s`, sampling=`1.0`, excluded=`health,actuator,ping,status,info,metrics`
- `SpanNamingUtil.resolveClassName("UserService_Subclass")` → `"UserService"` (strips CDI/CGLIB proxy suffixes)
- `MethodExclusionRules.isExcluded(name, configSet)` — excludes toString, hashCode, equals, clone and configured method names

## Security

```java
// Interface for authentication resolution
public interface AuthenticationResolver {
    String getAuthenticatedSubject();
    // Returns user ID, or AuthenticationConstants.ANONYMOUS / INCOMPLETE
}
```

### Outbound address guard

`OutboundAddressGuard` (opt-in, no Spring needed) — for server-side fetches of user-supplied URLs.

```java
OutboundAddressGuard guard = OutboundAddressGuard.create("10.20.0.0/16"); // varargs CIDR, may be empty
InetAddress[] addresses = InetAddress.getAllByName(host);                 // resolve once
guard.verify(host, addresses);                                            // then connect to these addresses only
```

- **Not protected:** a second lookup, calls through a proxy or a NAT64 gateway with an organisation's own prefix. Schemes and ports unrestricted. Verify redirect targets too.
- Refused by default: internal, reserved, cloud metadata (incl. `168.63.129.16`), IPv6 outside `2000::/3`.
- Embedded IPv4 (mapped, compatible, `64:ff9b::/96`, 6to4, Teredo) is judged and allowed by its IPv4 address.
- Invalid range (incl. host bits set) → `IllegalArgumentException` at creation. Allow `127.0.0.1/32` and `::1/128` separately.
- Any refused address, or none, refuses the host: `OutboundAddressRefusedException extends UnknownHostException`; names the host, not the resolved address.

### Encryption key ring

`EncryptionKeyRing` (no Spring needed) — encrypts text stored in a database; rotates keys without losing old data.

```java
EncryptionKeyRing keyRing = EncryptionKeyRing.builder("k2", currentKey) // encrypts new values
    .olderKey("k1", olderKey)                                           // decrypts only
    .legacyKey(legacyKey)                                               // optional: values without a key id
    .build();
String stored = keyRing.encrypt("secret");                              // k2:<Base64>
String text = keyRing.decrypt(stored);
```

- **Limits:** value not tied to row or column (database write access can copy it elsewhere); text length visible; rotate well before 2^32 encryptions per key; `null` not accepted.
- `encrypt` throws `IllegalArgumentException` for text with an unpaired surrogate (invalid Unicode).
- Format: `<keyId>:<Base64 of 12-byte nonce + ciphertext + 16-byte tag>`, AES-GCM, key id authenticated. Column: `keyId length + 1 + 4 × ⌈(UTF-8 bytes + 28) / 3⌉`.
- Keys: 16, 24 or 32 random bytes, not passwords. Key ids: 1–32 letters, digits, `_` or `-`. Legacy values: Base64 of nonce, ciphertext, tag; no authenticated data.
- Rotate: (several instances: first deploy new key as older everywhere) → make it current, previous as older → re-encrypt → remove older key. Remove legacy key once all is re-encrypted.
- Failed decryption → `DecryptionException` (message never includes value, key id or key material); invalid configuration (bad or reused key id, bad key, second legacy key) → `IllegalArgumentException` at creation.
- Not provided: key loading or storage, bulk re-encryption, JPA converter.

## Request-Scoped Cache

`RequestScopedCache<K, V>` (`io.github.jframe.cache`) — extend and implement `K getId(V)`. Declare the scope on the subclass: Spring `@Component` + `@RequestScope`; Quarkus `@RequestScoped` (startup fails without a scope).

Methods: `put`, `putAll`, `get` (Optional), `getOrLoad(id, loader returning Optional)`, `getAll`, `getAllOrLoad(ids, loader)`, `contains`, `size`, `remove`, `clear`.

## SQL Logging Control

```java
try (var s = SqlStatementLogging.suppress()) {
    repository.saveAll(batch); // SQL not logged
}
```

## Utilities

- `AmountUtils` — null-safe `BigDecimal` normalization guaranteeing minimum scale of two
- `Constants.Headers` — TX_ID_HEADER (`x-transaction-id`), REQ_ID_HEADER (`x-request-id`), L7_REQUEST_ID, rate limit headers
- `Constants.DateTime` — EUROPE_AMSTERDAM zone
- `RequestId` / `TransactionId` — InheritableThreadLocal UUID storage
- `PathDefinition` — Ant-style path matcher (`/api/**`, `/user/*`, `/item/?`), optionally per method
- `HttpBodyUtil` — truncate + mask request/response bodies for logging
- `ObjectMappers`, `ModelConverter`, `AbstractModelConverter`, `IndentUtil`
