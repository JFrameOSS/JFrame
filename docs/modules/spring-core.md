# jframe-spring-core

HTTP logging, exception handling, request-scoped caching, and auto-configuration for Spring Boot applications.

## Auto-configuration

Add the dependency and configure `jframe.application.*` properties — everything else activates automatically via `CoreAutoConfiguration`.

```yaml
jframe:
  application:
    name: my-service
    group: com.example
    version: 1.0.0
    environment: dev        # optional, default: dev
    url: http://localhost:8080  # optional
```

## HTTP logging

JFrame registers a filter chain that logs every HTTP request and response with structured fields in SLF4J MDC.

### Filter chain (execution order)

For filter names, orders and defaults, see [Filters](../configuration.md#filters). `UserIdentityFilter` is part of [`spring-otlp`](spring-otlp.md).

### Accessing request context

```java
// In any thread handling the request
String requestId = RequestId.get();       // UUID string or null
String txId = TransactionId.get();        // UUID string or null
```

The request-id and transaction-id filters are off by default. Enable them to set these values.

### Debug logging

Request, response and duration logs are written at DEBUG level. Request/response logging is skipped when DEBUG is off. To see the logs:

```yaml
logging:
  level:
    io.github.jframe.logging.logger.DefaultRequestResponseLogger: DEBUG
    io.github.jframe.logging.filter.type.RequestDurationFilter: DEBUG
```

### Path exclusions

```yaml
jframe:
  logging:
    exclude-paths:
      - /actuator/*
      - /health
```

### Sensitive field masking

JSON fields are automatically masked in logged request/response bodies:

```yaml
jframe:
  logging:
    fields-to-mask:
      - password
      - client_secret
      - secret
```

Headers and URLs: see [log masking](core.md#log-masking).

### Custom logger

Replace the default request/response logger:

```java
@Bean
public RequestResponseLogger myLogger() {
    return new MyCustomRequestResponseLogger();
}
```

The `@ConditionalOnMissingBean` on the default ensures your bean takes precedence.

## Exception handling

`JFrameResponseEntityExceptionHandler` is a `@RestControllerAdvice` that converts exceptions to RFC 9457 Problem Details error responses (`application/problem+json`). Registered with `@Order(Ordered.LOWEST_PRECEDENCE)` so application `@RestControllerAdvice` / `@ExceptionHandler` beans take precedence for exceptions they handle (including jFrame `HttpException` subtypes); jFrame handles the rest. Disabled via `jframe.exception.enabled=false`; backs off if the application defines its own `ErrorController`.

### Handled exceptions

| Exception | HTTP Status | Response type |
|-----------|-------------|---------------|
| `HttpException` (Dynamic) | Dynamic | `ErrorResponseResource` (error code + reason from `ApiError`) |
| `ValidationException` | 400 | `ValidationErrorResponseResource` (with field errors) |
| `RateLimitExceededException` | 429 | `RateLimitErrorResponseResource` (with limit and `Retry-After` headers) |
| `MethodArgumentNotValidException` | 400 | Validation errors from `@Valid` |
| Spring MVC exceptions (404, 405, 415, etc.) | Dynamic | `ErrorResponseResource` with jFrame enrichment |
| `AuthenticationException` | 401 | `ErrorResponseResource` |
| `AccessDeniedException` | 403 | `ErrorResponseResource` |
| `Throwable` (catch-all) | 500 | `ErrorResponseResource` |

`Retry-After` is whole seconds until the reset date, rounded up, at least 1; absent without a reset date. `ErrorResponseWriter`, used by security filters, sends the same headers. `X-RateLimit-Reset` and `Retry-After` are sent only with a reset date.

### Fallback `/error` controller

`JFrameErrorController` handles errors outside MVC (exceptions thrown in filters, `response.sendError`) and returns jFrame Problem Details instead of Spring Boot's default error body. The `instance` field is set to the original request path. `txId` is included only when the transaction-ID filter is on, like the MVC handler. Disabled via `jframe.exception.enabled=false`; backs off if the application defines its own `ErrorController`.

### Error response format

RFC 9457 Problem Details with jFrame extension members:

```json
{
  "title": "Not Found",
  "status": 404,
  "detail": "User not found",
  "instance": "/api/users/42",
  "errorCode": "USER_001",
  "txId": "abc-123",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "spanId": "00f067aa0ba902b7"
}
```

Content type: `application/problem+json`. Absent extension members are omitted (never `null`). `type` is omitted unless `jframe.exception.type-base-uri` is configured.

### Built-in enrichers

Five enrichers come with `spring-core`. `spring-otlp` adds `TracingResponseEnricher`.

| Enricher | Adds |
|----------|------|
| `ErrorCodeResponseEnricher` | `errorCode`, `detail` (from `ApiError` or HTTP status) |
| `MethodArgumentNotValidResponseEnricher` | `errors` extension (field violations from `@Valid`) |
| `ValidationErrorResponseEnricher` | `errors` extension (field violations from `ValidationException`) |
| `RateLimitResponseEnricher` | `limit`, `remaining`, `resetDate` extensions (rate limit headers and `Retry-After` still set) |
| `TransactionIdResponseEnricher` | `txId` extension |
| `TracingResponseEnricher` *(spring-otlp)* | `traceId`, `spanId` extensions |

Enrichers run in deterministic order: built-ins first (via `@Order(ErrorResponseEnricher.BUILT_IN_ORDER)`), then application enrichers.

### Custom error enricher

Add fields to every error response:

```java
@Configuration
public class ErrorHandlingConfig {
    @Bean
    @Order(ErrorResponseEnricher.BUILT_IN_ORDER + 100)  // after built-ins
    public ErrorResponseEnricher tenantEnricher() {
        return (resource, throwable, request, httpStatus) -> {
            String tenantId = request.getHeader("X-Tenant-ID");
            if (tenantId != null) {
                resource.addExtension("tenantId", tenantId);
            }
        };
    }
}
```

**Signature:** `doEnrich(ErrorResponseResource, Throwable, WebRequest, HttpStatus)` — `httpStatus` is an `HttpStatus` enum.

**Available methods:**
- `resource.setErrorCode(String)` — override error code
- `resource.setDetail(String)` — override detail message
- `resource.addExtension(String key, Object value)` — add extension member

### Throwing exceptions

```java
// Simple HTTP exceptions (no-arg or cause-only)
throw new BadRequestException();
throw new ResourceNotFoundException();

// API errors with error codes
throw new HttpException(MyErrors.USER_NOT_FOUND);
throw new HttpException(MyErrors.USER_NOT_FOUND, cause);

// Validation errors
Validator<CreateUserRequest> validator = (obj, result) -> {
    result.rejectField("email", obj.getEmail())
        .whenNull()
        .orWhen(e -> !e.contains("@"), "invalid_email");
};
validator.validateAndThrow(request);

// Rate limiting
throw new RateLimitExceededException(100, 0, resetDate);
```

## Request-scoped caching

[`RequestScopedCache`](core.md#request-scoped-cache) prevents duplicate queries within one request. Annotate your subclass with `@Component` and `@RequestScope`.

```java
@Component
@RequestScope
public class UserCache extends RequestScopedCache<Long, User> {
    @Override
    protected Long getId(User user) {
        return user.getId();
    }
}

// In your service
@Service
public class UserService {
    private final UserCache cache;
    private final UserRepository repo;

    public Optional<User> getUser(Long id) {
        return cache.getOrLoad(id, repo::findById);
    }
}
```

## Scheduled task context

`@Scheduled` methods automatically get request/transaction IDs via `ScheduledAspect`:

```java
@Scheduled(fixedRate = 60000)
public void processQueue() {
    // RequestId and TransactionId are set automatically
    // MDC contains request.id and transaction.id
    log.info("Processing queue");
}
```

## Outbound HTTP logging

Log outgoing RestTemplate calls:

```java
@Bean
public RestTemplate restTemplate(LoggingClientHttpRequestInterceptor interceptor) {
    RestTemplate rt = new RestTemplate();
    rt.getInterceptors().add(interceptor);
    return rt;
}
```

Headers and URL secrets are [masked](core.md#log-masking).

## Resource loading

`ResourceLoaderUtil` reads classpath resources through `getResource`, `getResourceAsString` and `getResourceFile`.

**Warning:** it also accepts `file:` and other URLs, so never pass user input.

## Mappers

`SharedMapperConfig` declares `uses = { UuidMapper.class, AmountMapper.class }`. Any mapper annotated `@Mapper(config = SharedMapperConfig.class)` inherits these implicit conversions.

**This means `UUID` to `String` now converts automatically in your mappers.** If you already declare your own `UUID` to `String` mapping method, MapStruct will report an ambiguous mapping at compile time. Resolve it by qualifying the mapping, or by removing your own method in favour of the shared one.

`DateTimeMapper` is deliberately NOT in the registry. Three of its four methods assume UTC, and auto-applying `LocalDateTime` to `ZonedDateTime` across a non-UTC estate would silently shift timestamps. Opt in explicitly where you want it:

```java
@Mapper(config = SharedMapperConfig.class, uses = DateTimeMapper.class)
public interface OrderMapper {
    OrderDto toDto(Order order);
}
```

Consumer-level `uses` merges with the config-level registry rather than replacing it, so both sets of conversions are available.
