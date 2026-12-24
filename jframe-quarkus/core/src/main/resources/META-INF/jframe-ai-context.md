# jframe-quarkus-core — AI Context

> Quarkus adapter for jframe. JAX-RS exception mappers, request/response filters, ECS logging, CDI producers, and OpenAPI integration.

## Exception Mappers

All extend `AbstractExceptionMapper<T>` (`@Provider @ApplicationScoped`).

| Mapper | Exception | Status |
|--------|-----------|--------|
| `HttpExceptionMapper` | `HttpException` | From `exception.getHttpStatus()` |
| `WebApplicationExceptionMapper` | `WebApplicationException` (JAX-RS) | From exception |
| `ConstraintViolationExceptionMapper` | `ConstraintViolationException` (Bean Validation) | 400 |
| `ValidationExceptionMapper` | `ValidationException` | 400 |
| `RateLimitExceededExceptionMapper` | `RateLimitExceededException` | 429 + X-RateLimit-* and `Retry-After` headers |
| `ThrowableMapper` | `Throwable` (catch-all) | 500 (generic message) |

Quarkus returns the same `errorCode` as Spring for all 4xx statuses. Switch mappers off with `jframe.exception.enabled=false` (build time).

**Response format:** RFC 9457 Problem Details (`application/problem+json`) with jFrame extension members.

**Response enrichment:** `ErrorResponseEntityBuilder` creates base response via `DefaultErrorResponseFactory`, then applies the `ErrorResponseEnricher` beans: ErrorCode, ConstraintViolation, ValidationError, RateLimit, TransactionId (+ Tracing with jframe-quarkus-otlp).

## JAX-RS Filters

### Inbound Filters

All `@Provider`, implement `ContainerRequestFilter` and/or `ContainerResponseFilter`.

| Filter | `{name}` | Enabled | @Priority | MDC Fields | Purpose |
|--------|----------|---------|-----------|------------|---------|
| `TransactionIdFilter` | `transaction-id` | `false` | 100 | `transaction.id` | Reads or generates a transaction ID |
| `RequestIdFilter` | `request-id` | `false` | 200 | `request.id` | Generates a request ID |
| `RequestDurationFilter` | `request-duration` | `true` | 300 | `transaction.duration.ms`, `event.duration` | Measures request duration |
| `RequestResponseLogFilter` | `request-response` | `true` | 400 | request/response fields | Logs HTTP request/response, without response bodies |
| `LoggingContextCleanupFilter` | — | always | 0 | — | Clears ids and MDC after each request |

`UserIdentityFilter` (`@Priority(250)`) is in `jframe-quarkus-otlp`.

### Outbound Filters (`ClientRequestFilter`)

| Filter | `{name}` | Enabled | @Priority | Purpose |
|--------|----------|---------|-----------|---------|
| `OutboundCorrelationFilter` | `outbound-correlation` | `false` | 100 | Adds `x-transaction-id` and `x-request-id` to outbound calls |
| `OutboundLoggingFilter` | `outbound-logging` | `false` | 300 | Logs outbound request/response, URL secrets masked |

Register outbound filters on your JAX-RS client. Toggle filters with `jframe.logging.filters.{name}.enabled`.

**Correlation ids:** with the id filters enabled, responses carry `x-request-id` and `x-transaction-id`, also on error responses and unmatched paths. A header already set is kept. Limit: if a request moves off a worker thread, the ids stay on that thread until it handles another request.

**Debug logging:** request, response and duration logs are written at DEBUG. Loggers: `io.github.jframe.logging.logger.DefaultRequestResponseLogger`, `io.github.jframe.logging.filter.type.RequestDurationFilter`. Sensitive headers are masked.

**Response bodies are not logged.** `jframe.logging.response-length` has no effect on Quarkus. Planned for 2.1.0.

## Configuration

### `jframe.application` (ApplicationConfig, @ConfigMapping)

| Property | Default | Description |
|----------|---------|-------------|
| `name` | `--- UNSET ---` | Service name |
| `group` | `--- UNSET ---` | Service namespace |
| `version` | `--- UNSET ---` | Service version |
| `environment` | `dev` | Environment |
| `url` | `http://localhost:8080` | Base URL |

### `jframe.logging` (LoggingConfig, @ConfigMapping)

| Property | Default | Description |
|----------|---------|-------------|
| `disabled` | `false` | Stops outbound call logging only; use the filter toggles |
| `responseLength` | `-1` | No effect on Quarkus |
| `bodyExcludedContentTypes` | `multipart/form-data` | Exclude body for types |
| `excludePaths` | `/actuator/*` | Paths to exclude |
| `fieldsToMask` | `password, keyPassphrase, client_secret, secret` | Sensitive fields |
| `allowedContentTypes` | JSON, XML, form-data, text variants | Loggable types |

### `jframe.logging.filters` (FilterConfig, @ConfigMapping)

Each sub-config has `enabled()`: `transactionId` (default: `false`), `requestId` (default: `false`), `requestDuration` (default: `true`), `requestResponse` (default: `true`), `outboundCorrelation` (default: `false`), `outboundLogging` (default: `false`), `userIdentity` (default: `true`).

## CDI Producers

| Producer | Bean | Purpose |
|----------|------|---------|
| `FilterVoterProducer` | `FilterVoter` | Media type + path voting |
| `PasswordMaskerProducer` | `PasswordMasker` | Sensitive field masking |
| `RequestResponseLoggerProducer` | `RequestResponseLogger` | HTTP logging facade |
| `JFrameJacksonCustomizer` | `tools.jackson.databind.ObjectMapper` | Jackson 3 config (LOWER_CAMEL_CASE, no indent, ISO dates) |

## OpenAPI Integration

`JFrameErrorResponseFilter` (`OASFilter`) — adds missing error responses (400 `oneOf` incl. invalid sort/search/page, 401, 403, 404, 429, 500) to all operations, under `application/problem+json`, registering missing schemas.

## Scheduled Task Support

`@ScheduledWithContext` — CDI interceptor binding. `ScheduledContextInterceptor` generates RequestId + TransactionId, tags MDC, clears in finally.

## Request-Scoped Cache

`io.github.jframe.cache.RequestScopedCache<K, V>` from jframe-core. Extend and annotate with `@RequestScoped`. Without a scope annotation, startup fails.

## Startup Logging

`CorePackageLogger` — logs application metadata and registered `JFrameFilter` instances on `StartupEvent`.
