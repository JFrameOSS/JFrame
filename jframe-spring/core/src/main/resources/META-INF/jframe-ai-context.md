# jframe-spring-core — AI Context

> Spring Boot 4.x adapter for jframe. Auto-configures filters, exception handling, logging, and Jackson.

## Auto-Configuration

`CoreAutoConfiguration` — registered via `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.

- Imports `JacksonConfig`, `CorePackageLogger`, `ExceptionConfiguration`, `LoggingConfiguration` (which imports `FilterConfiguration`)
- Enables `ApplicationProperties`, `LoggingProperties`
- Component-scans `io.github.jframe.util.mapper` only
- Loads defaults from `classpath:jframe-properties.yml`

## Configuration Properties

### `jframe.application` (ApplicationProperties)

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `name` | String | `--- UNSET ---` | Service name (@NotBlank) |
| `group` | String | `--- UNSET ---` | Service namespace (@NotBlank) |
| `version` | String | `--- UNSET ---` | Service version (@NotBlank) |
| `environment` | String | `dev` | Environment (dev, test, staging, prod) |
| `url` | String | `http://localhost:8080` | Base URL |

### `jframe.logging` (LoggingProperties)

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `disabled` | boolean | `false` | No effect on Spring; use the filter toggles |
| `responseLength` | int | `-1` | Body length limit for logs (-1 = unlimited): bytes for server responses, characters for request and outbound client bodies |
| `bodyExcludedContentTypes` | List | `multipart/form-data` | Content types to exclude body |
| `excludePaths` | List | `/actuator/*` | Paths to exclude from logging |
| `fieldsToMask` | List | `password, keyPassphrase, client_secret, secret` | Sensitive field names |
| `allowedContentTypes` | List | JSON, XML, form-data, text variants | Loggable content types |

## Servlet Filters

`spring-core` filters extend `AbstractGenericFilter` (extends `OncePerRequestFilter`). Set `jframe.logging.filters.{name}.enabled` and `.order`. Lower order runs earlier.

Request, response and duration logs are written at DEBUG. Request/response logging is skipped when DEBUG is off. Loggers: `io.github.jframe.logging.logger.DefaultRequestResponseLogger`, `io.github.jframe.logging.filter.type.RequestDurationFilter`.

| Filter | `{name}` | Enabled | Order | MDC Fields | Purpose |
|--------|----------|---------|-------|------------|---------|
| `RequestIdFilter` | `request-id` | `false` | -900 | `request.id` | Generates a request ID |
| `TransactionIdFilter` | `transaction-id` | `false` | -800 | `transaction.id` | Reads or generates a transaction ID |
| `RequestResponseLogFilter` | `request-response` | `true` | -700 | request/response fields | Logs HTTP request/response |
| `RequestDurationFilter` | `request-duration` | `true` | -600 | `transaction.duration.ms`, `event.duration` | Measures request duration |

`UserIdentityFilter` (order 100) is in `jframe-spring-otlp`.

## Global Exception Handling

`JFrameResponseEntityExceptionHandler` — registered as `@Bean` (`@ConditionalOnMissingBean`), `@Order(Ordered.LOWEST_PRECEDENCE)` (fallback; application `@RestControllerAdvice` / `@ExceptionHandler` beans take precedence). All bodies are RFC 9457 Problem Details (`application/problem+json`). Switch off with `jframe.exception.enabled=false`.

| Exception | Status | Response Type |
|-----------|--------|---------------|
| `HttpException` | Varies | `ErrorResponseResource` |
| `RateLimitExceededException` | 429 | `RateLimitErrorResponseResource` + X-RateLimit-* and `Retry-After` headers |
| `ValidationException` | 400 | `ValidationErrorResponseResource` |
| `AuthenticationException` | 401 | `ErrorResponseResource` |
| `AccessDeniedException` | 403 | `ErrorResponseResource` |
| `MethodArgumentNotValidException` | 400 | `MethodArgumentNotValidResponseResource` |
| Other Spring MVC exceptions (404, 405, 415, ...) | Varies | `ErrorResponseResource` |
| `Throwable` | 500 | `ErrorResponseResource` |

**Fallback** — `JFrameErrorController` replaces Boot's `/error` handling, so errors from filters and `sendError` are Problem Details too. Backs off when the app defines its own `ErrorController`.

**Enrichers** — `ErrorResponseEnricher` beans, ordered by `@Order` (built-ins at `ErrorResponseEnricher.BUILT_IN_ORDER`): ErrorCode, TransactionId, RateLimit, MethodArgumentNotValid, ValidationError (+ Tracing with spring-otlp).

`Retry-After` is whole seconds (rounded up, minimum 1), only with a reset date. `ErrorResponseWriter` (filters) sends the same `X-RateLimit-Limit`/`-Remaining`/`-Reset` and `Retry-After`; `-Reset` and `Retry-After` only with a reset date. Its body has `limit`, `remaining`, `resetDate`, also without an application context.

## Outbound HTTP Logging

`LoggingClientHttpRequestInterceptor` — `ClientHttpRequestInterceptor` for RestTemplate/RestClient.

```java
@Bean
public RestTemplate restTemplate(LoggingClientHttpRequestInterceptor interceptor) {
    RestTemplate rt = new RestTemplate();
    rt.getInterceptors().add(interceptor);
    return rt;
}
```

Logs request/response bodies, headers. Tags MDC with `CALL_STATUS` (SUCCESS/TIMEOUT/FAILURE). Sensitive headers and URL secrets are masked.

## Scheduled Task Support

`ScheduledAspect` — AOP aspect for `@Scheduled` methods. Auto-generates `RequestId` + `TransactionId`, tags MDC, clears in finally.

## Jackson Configuration

`JacksonConfig` — `JsonMapperBuilderCustomizer`:
- Include: ALWAYS (even nulls)
- Disable: FAIL_ON_UNKNOWN_PROPERTIES, INDENT_OUTPUT, WRITE_DATES_AS_TIMESTAMPS
- Naming: LOWER_CAMEL_CASE

## Request-Scoped Cache

```java
// io.github.jframe.cache.RequestScopedCache lives in jframe-core. Declare the scope yourself.
@Component @RequestScope
public class UserCache extends RequestScopedCache<Long, User> {
    @Override protected Long getId(User entity) { return entity.getId(); }
}
// cache.getOrLoad(id, repo::findById)
// cache.getAllOrLoad(ids, repo::findAllById)
```

## Utilities

- `ResourceLoaderUtil` — `getResourceFile(path)`, `getResourceAsString(path)`, `getResource(path)`; also accepts `file:` and other URLs, so never pass user input
- `AmountUtils` — null-safe `BigDecimal` normalization guaranteeing minimum scale of two
- `UuidMapper` — MapStruct mapper for UUID to String conversion
- `AmountMapper` — MapStruct mapper for BigDecimal normalization
- `DateTimeMapper` — MapStruct mapper for ZonedDateTime/OffsetDateTime/LocalDateTime (UTC)
- `FilterVoter` — combines `MediaTypeVoter` + `RequestVoter` for filter decisions
- `CorePackageLogger` — logs app metadata + registered filters at startup
