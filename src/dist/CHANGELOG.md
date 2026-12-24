# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.0.0] — 2026-12-24

Upgrading from 1.9.0: see the [upgrade guide](../../docs/migration/2.0.0-upgrading.md).

### Added

- **`ValidationResult.throwIfInvalid()`** — throws `ValidationException` when the result has errors
- **`UUID` and `DECIMAL` search types** — `UuidField` and `DecimalField` match a single value; prefix with `!` to invert
- **Custom search filters** — `addField(field, column, SearchFilter, sortable)` registers your own predicate (search type `CUSTOM`, which throws `IllegalArgumentException` without a filter)
- **`ignoreMalformed(fields)` and `ignoreBlank(fields)`** — opt in per search field to skip the filter; skipping widens results, and rejecting malformed values stays the default
- **`TracedRestClientFactory`** (Spring OTLP) — `RestClient.Builder` with tracing, verified TLS, positive timeouts and an application `User-Agent`; define your own bean to replace it
- **`HttpClientSSLFactory.createRequestFactory(TlsOptions, Duration, Duration)`** — `Duration` timeouts
- **`OutboundAddressGuard`** — opt-in refusal of hosts that resolve to internal or reserved addresses, with allowed CIDR ranges; throws `OutboundAddressRefusedException`
- **Guarded HTTP clients** — `TracedRestClientFactory.builder(...)` and `HttpClientSSLFactory.createRequestFactory(...)` overloads that take an `OutboundAddressGuard`
- **`EncryptionKeyRing`** — AES-GCM text encryption with an authenticated key id, key rotation and an optional legacy key; decryption failures throw `DecryptionException`, invalid Unicode input to `encrypt` throws `IllegalArgumentException`
- **`HttpUriMasker`** — removes user info and masks sensitive query parameters in URIs
- **`ApiStatus.UNPROCESSABLE_CONTENT`** (422)
- **`FieldRejection.whenNullOrBlank(code)`** — rejects `null` or blank text
- **`Retry-After`** — sent on 429 responses that have a reset date

### Changed

- **BREAKING: Spring Boot 4.2 is the minimum** (4.2.1, was 4.1.3) for the Spring modules; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: Swagger 3.0 and springdoc 3.3** (were 2.2.56 and 3.2.0) — `swagger-annotations-jakarta` is now `swagger-annotations`, Swagger mappers use Jackson 3 and getters such as `getETag()` are documented as `ETag`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **Spring Boot 4.2 defaults** — `X-Forwarded-Prefix` ignored, Tomcat relative redirects and WebFlux multipart limits; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **OpenTelemetry instrumentation 2.34.0** (was 2.28.1) — new span attributes and connection pool metric names; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **Quarkus 3.40.2.1** (was 3.40.1.2); Quarkus modules compile against JAX-RS 3.1 (was 4.0)
- **Other dependencies** — Jackson 3.3.1, Logback 1.6.10, datasource-proxy 1.11.2
- **BREAKING: `SearchType`** gains `UUID`, `DECIMAL` and `CUSTOM`; exhaustive switches need the new constants
- **BREAKING: `ApiStatus` replaces `Response.Status`** in `ApiError`, `HttpException` and `JFrameErrorCode`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: Validation takes `Predicate`** instead of Hamcrest `Matcher` in `ValidationResult` and `FieldRejection`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: `WebClient` support moved** — `HttpFilter.getExchangeFilter` to `ReactiveHttpFilter` and `HttpLogger.logReactiveResponse` to `ReactiveHttpLogger`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: `SpanManager.injectTraceContext`** takes a carrier and a `TextMapSetter`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: `SpanManager`, `TracingResponseEnricher`, `TracingAspect` and `DefaultRequestResponseLogger` constructors**, and `CoreAutoConfiguration.requestResponseLogger(...)`, take a `PasswordMasker`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: Blank `NUMERIC` search values** are rejected with 400 (was: filtered on 0); see [upgrade guide](../../docs/migration/2.0.0-upgrading.md#search-both)
- **BREAKING: Quarkus 4xx `errorCode` values** match Spring for 413, 414, 418, 421 to 426 (and 422, was `422`); `detail` changes too; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **BREAKING: `RequestScopedCache`** moved to `jframe-core` (same package); Quarkus subclasses must declare `@RequestScoped`; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **`RequestScopedCache.getAllOrLoad`** (Spring) always throws for a `null` `batchLoader`
- **`RestClient` and `RestTemplate` response logging** — logged once the body is read or the response closed, with new truncation markers; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)
- **422 responses** — Problem Details `title` is "Unprocessable Content" (was "Client Error")
- **Empty `WebClient` response bodies** — reach the caller as empty; `bodyToMono(String.class)` used to give `""`
- **`WebClient` response logging** — logged once the body is read, released, cancelled or has failed, not at all if never subscribed to
- **Span query attributes** — outbound client spans (Spring) and error spans (Quarkus) record the query as sent, not decoded

### Removed

- **BREAKING: `Constants` members** — `Percentages`, `CSVConstants`, `Time`, `KeyGeneration`, `Encoder`, `Intervals`, `Headers.X_CLIENT_VERSION`, `Protocols.HTTP` and `HTTPS`, `Characters.HYPHEN`, `DateTime.DEFAULT_TIMEZONE`, `FORMATTER` and `START_OF_EPOCH`
- **BREAKING: `FieldRejection.or(...)` with arguments** — use `orWhen(...)`; the no-argument `or()` stays
- **BREAKING: `AbstractSearchMetaData.getFactories()`**
- **BREAKING: `BufferedClientHttpResponse(ClientHttpResponse, int)`** constructor (Spring)
- **BREAKING: Quarkus `InvalidPageExceptionMapper`, `InvalidSortExceptionMapper` and `InvalidSearchExceptionMapper`** — `HttpExceptionMapper` returns the same responses
- **BREAKING: Transitive Hamcrest, JAX-RS and WebFlux** — declare the ones you use; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md)

### Fixed

- **`ResourceLoaderUtil`** tries the given path first, so paths containing or ending in `resources` load; unresolved paths with nothing after the `resources` folder throw `ResourceNotFoundException`
- **Outbound trace context** — called services now appear under the client span, in the same trace
- **`WebClient` `traceparent`** — an existing header is replaced instead of duplicated
- **`WebClient` spans** — failed calls end with an error, cancelled calls end without error status; the span ends when response headers arrive, so later body failures are not marked
- **`WebClient` MDC** — the call's transaction and request ids are no longer left on the thread after the response; see [upgrade guide](../../docs/migration/2.0.0-upgrading.md#webclient-spring)
- **`WebClient` response bodies** — streamed to the caller, so logging no longer fails bodies above 256 KB; body read errors reach the caller unchanged; response cookies are kept when logging is on
- **Client spans** — current while a `RestClient` or `RestTemplate` call executes; for `WebClient` only until `subscribe` returns
- **Spring request logging context** (response body, URI, status, duration) no longer leaks to the next request on the same thread
- **Quarkus correlation ids** — returned after thread switches, on unmatched paths and on aborted requests; logging context is cleared after each request
- **Date and numeric range filters** join nested columns once
- **Rate limit headers** (Spring) — and body fields, also sent on errors written by `ErrorResponseWriter`, for example from filters

### Security

- **Credential headers** — `X-Api-Key`, `Api-Key`, `X-Auth-Token`, `X-Access-Token`, `Private-Token`, `X-CSRF-Token`, `X-XSRF-Token` and `X-Amz-Security-Token` are masked by default
- **Default masked fields** (Spring) — `client_secret` and `secret` were not masked by default in releases 0.2.0 to 1.9.0; all four documented fields now are. Check existing logs and rotate exposed values. Own `jframe.logging.fields-to-mask` lists and Quarkus are unaffected
- **Header logging** — `Authorization`, `Cookie` and other credential headers were logged in clear text by Spring (inbound and `LoggingClientHttpRequestInterceptor`; releases 0.2.0 to 1.9.0) and Quarkus (inbound; 1.0.0 to 1.9.0); they are now masked. Check existing logs for credentials and rotate any that were exposed
- **URL secrets** — masked in span query attributes, `HttpFilter`, `ReactiveHttpFilter` and Spring `LoggingClientHttpRequestInterceptor` request logs, and Quarkus outbound logs; URL credentials are also masked in exceptions recorded on spans
- **Apache Tomcat 11.0.30** (was 11.0.27) — fixes [CVE-2026-118028](https://tomcat.apache.org/security-11.html) (`RewriteValve` rules do not stop processing) and other Tomcat advisories
- **springdoc 3.3.1** — fixes [GHSA-x95v-pjqx-w86x](https://github.com/springdoc/springdoc-openapi/security/advisories/GHSA-x95v-pjqx-w86x): a request's `Host` header could leak into the OpenAPI description served to other clients
- **OpenTelemetry API 1.68.0** (Spring modules, was 1.62.0) — fixes [CVE-2026-118259](https://github.com/open-telemetry/opentelemetry-java/security/advisories/GHSA-ccrj-gw8r-854m), excessive CPU use when parsing `tracestate`. Quarkus OTLP modules still resolve 1.62.0; see [known issues](../../docs/modules/quarkus-otlp.md#known-issues)

### Known limitations

- **Quarkus response bodies** are not logged, and `jframe.logging.response-length` has no effect there; planned for 2.1.0

## [1.9.0] — 2026-11-19

### Added

- **`MULTI_NUMERIC` search type** — `MultiNumericField` generates an `IN (...)` predicate from a list of integer values; input via `textValueList` (strings parsed to integers, unparseable values skipped)
- **`NUMERIC_RANGE` search type** — `NumericRangeField` generates `>=` and/or `<=` predicates from optional `fromNumericValue` / `toNumericValue` integers; both bounds are nullable
- **`NULL_CHECK` search type** — `NullCheckField` generates `IS NOT NULL` (`textValue` `true`) or `IS NULL` (`false`) on a column
- **`jframe.datasource.proxy.enabled`** (default `true`) — opt out of the SQL-logging `DataSource` proxy
- **`TlsOptions` for `HttpClientSSLFactory`** — choose TLS trust explicitly: `defaultTrustStore()` (JVM cacerts, certificate + hostname verification), `customTrustStore(path, password)`, `sslBundle(SslBundle)` (Spring Boot `spring.ssl.bundle.*`) or `trustAll()` (development only, logs a warning)

### Changed

- **BREAKING: `HttpClientSSLFactory.createRequestFactory(TlsOptions, connectTimeoutSeconds, readTimeoutSeconds)`** — replaces the boolean signature; see [migration guide](../../docs/migration/1.9.0-http-client-tls.md)
- **BREAKING: TLS setup failures** in `HttpClientSSLFactory.createRequestFactory` throw `IllegalStateException` (with cause) instead of `HttpException` (500)
- **`tracer` bean** backs off when the application defines its own `Tracer`
- **Connect timeout** — `connectTimeoutSeconds` now also sets the socket connect timeout, not only the connection-pool checkout timeout
- **BREAKING: Quarkus `OpenTelemetryConfig`** is now a `@ConfigMapping` interface; malformed values fail at startup
- **BREAKING: `jframe-quarkus-otlp`** exposes `quarkus-arc`, `quarkus-core` and `quarkus-opentelemetry` as `api` dependencies
- **BREAKING: `HttpLogger.logRequest` / `logResponse`** take a `PasswordMasker`
- **Spring outbound response body** is buffered only when `HttpLogger` DEBUG logging is enabled

### Removed

- **BREAKING: `ErrorResponseWriter.write(request, response, Response.Status, String, String)`** — deprecated since 1.8.0; use `write(request, response, ApiError)` or `write(request, response, HttpException)`
- **BREAKING: `HttpClientSSLFactory.getTrustAllManager()`** is now private; use `TlsOptions.trustAll()`
- **BREAKING: `DatasourceProxyConfiguration` no longer implements `BeanPostProcessor`** — the post-processor is a static `@Bean`
- **Stale `jframe.logging.filters.tracing-id.*` configuration metadata** (filter removed in 1.5.0)
- **`createRequestFactory(boolean, String, String, int, int)`** — use `TlsOptions.customTrustStore(...)` for `true`, `TlsOptions.trustAll()` (or preferably `defaultTrustStore()`) for `false`

### Fixed

- **SQL logging suppression** now actually suppresses query logging
- **Nested suppression** (`SqlStatementLogging`, `HttpRequestLogging`) restores the outer state on close
- **`AntStylePathMatcher`** no longer suffers catastrophic backtracking on pathological patterns
- **Reactive outbound response** is no longer returned with a consumed body after logging

### Security

- **Password masker leaks and crashes** — escaped backslash before closing quote, truncated/unterminated values, input ending after key and Unicode case folding
- **Credential headers masked in outbound logging** — `Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie` and headers named after a fields-to-mask entry (Spring `HttpLogger`, Quarkus `OutboundLoggingFilter`)

## [1.0.0] — 2026-04-03

### Added

#### Multi-framework architecture
- **`jframe-core` module** — framework-agnostic shared library extracted from Spring modules
  - Exception hierarchy (`JFrameException`, `HttpException`, `ApiException`, `ValidationException`, `RateLimitExceededException`)
  - `ExceptionResponseFactory` interface for pluggable exception-to-response mapping
  - `ConstraintViolationResponseResource` for constraint violation error responses
  - Fluent validation API (`Validator<T>`, `ValidationResult`, `FieldRejection` DSL)
  - Search specification framework (`SearchSpecification<T>`, `BaseSearchSpecification`, 10 field types)
  - Pagination models (`SortablePageInput`, `PageResource<T>`, `SearchCriterium`)
  - `RequestId` / `TransactionId` thread-local context holders
  - JSON utilities (`ObjectMappers`), model converters, constants
- **Quarkus support** — full adapter modules for Quarkus applications
  - `jframe-quarkus-core`: JAX-RS exception mappers, request/response logging filters, request-scoped caching, Jackson ObjectMapper producer, `@ScheduledWithContext` CDI interceptor
  - `jframe-quarkus-jpa`: Panache-based search repository, specification builder, page mapping, SQL query logging
  - `jframe-quarkus-otlp`: OpenTelemetry CDI interceptors (`@Traced`, `@LogExecutionTime`), W3C trace propagation, outbound tracing filter, span management
  - `jframe-quarkus-otlp-deployment`: Quarkus build-time extension processor for auto-discovering `@Traced` beans via Jandex
- **Spring adapter classes** for bridging `jframe-core` types to Spring equivalents
  - `JpaSearchSpecification` — wraps `SearchSpecification<T>` as Spring `Specification<T>`
  - `SpringPageAdapter` — converts query results to `PageResource<T>`

#### Observability
- **ECS-compliant structured logging** — `EcsFields`, `EcsFieldNames`, `EcsField` with 40+ Elastic Common Schema field constants for consistent MDC tagging
  - `MdcLogContext` utility for scoped MDC field management
  - `long` overloads — `tag(field, long)`, `tagCloseable(field, long)`, and `and(field, long)` for numeric identifiers
  - Event fields (`EVENT_REASON`, `EVENT_TYPE`), HTTP client fields, event value constants
- **`UserIdentityFilter`** (Spring + Quarkus) — sets authenticated user identity in MDC once per request, removing duplicate lookups from tracing interceptors
- **`ScheduledTaskEnricher`** strategy pattern — pluggable interface for enriching `@Scheduled` task tracing spans
  - `TracingScheduledTaskEnricher` (Spring OTLP) — creates dedicated spans with `otel.library.name` and execution metadata
  - `ScheduledAspect` (Spring core) — AOP-based `@Scheduled` context propagation with transaction IDs
- **`MethodExclusionRules`** — configurable method name exclusion for auto-tracing (excludes synthetic, Object, and common framework methods)
- **`SpanNamingUtil`** — utility for generating consistent `ClassName.methodName` span names
- **`OtlpDefaults`** — shared OpenTelemetry default values (service name, excluded URLs, resource attributes)
- **`OpenTelemetryConstants`** — shared span attribute key constants extracted to `jframe-core`
- **`AuthenticationConstants`** + **`AuthenticationResolver`** — framework-agnostic authentication abstraction in `jframe-core`

#### Quarkus-specific
- **`AbstractExceptionMapper<T>`** base class — eliminates boilerplate across 5 JAX-RS exception mappers
- **`JFrameErrorResponseFilter`** (OASFilter) — automatically adds 400/429/500 error responses to all OpenAPI operations
- **Jandex indexing** for all Quarkus modules — generates `META-INF/jandex.idx` for build-time CDI and `@ConfigMapping` discovery
- **`PasswordMaskerProducer`** CDI bean — auto-wires `PasswordMasker` from `LoggingConfig.fieldsToMask()`
- **MicroProfile Config defaults** — `META-INF/microprofile-config.properties` in core and OTLP matching Spring's `jframe-properties.yml`
- **`ApplicationConfig.url()`** property — matches Spring's `ApplicationProperties.url`

#### Shared utilities
- **`AntStylePathMatcher`** — framework-agnostic Ant-style path matching (no Spring dependency required)
- **`DetailedQueryEntryCreator`** + **`SqlStatementLogging`** — shared SQL query logging extracted to `jframe-core`

#### Build & CI
- **Java 25 LTS toolchain** with `options.release = 21` for consumer bytecode compatibility
- **Foojay resolver plugin** for automatic JDK provisioning in CI
- **CycloneDX SBOM generation** — aggregated BOM in CycloneDX 1.6 format with license text and serial numbers
- **CI artifact uploads** — test results and SBOM published as workflow artifacts
- **CI workflow modernization** — bumped to actions/checkout@v6, setup-java@v5, upload-artifact@v7, gradle/actions@v6; reads Java version from `mise.toml`
- **`llms-full.txt`** + per-module **`META-INF/jframe-ai-context.md`** — AI-friendly documentation for LLM code assistants

### Fixed
- **`PasswordMasker` break-on-first-match** — masking loop no longer overwrites match result with subsequent masker evaluations; short-circuits on first successful match
- **Case-insensitive password field matching** — `MaskedPasswordBuilder` now matches field names case-insensitively (e.g., `"Password"` and `"password"` both masked)
- **`MethodExclusionRules` prefix exclusions** — removed `get`/`set`/`is` prefix-based exclusions that incorrectly blocked service-layer spans like `getUser()` or `setStatus()`
- **`DatasourceProxyProducer` CDI ambiguous resolution** — fixed dual `DataSource` bean conflict by using `@Alternative @Priority(1)` and injecting `AgroalDataSource` directly
- **OTLP dependencies scope** — `jframe-quarkus-otlp` OpenTelemetry deps changed from `compileOnly` to `api` preventing consumer `UnsatisfiedResolutionException`

### Changed
- **Module rename** — Spring modules renamed for multi-framework clarity
  - `starter-core` → `jframe-spring-core`
  - `starter-jpa` → `jframe-spring-jpa`
  - `starter-otlp` → `jframe-spring-otlp`
- **Consolidated module layout** — nested `jframe-spring/` and `jframe-quarkus/` directory structure
- **ECS naming convention** — renamed `KibanaLogFields` → `EcsFields`, `KibanaLogFieldNames` → `EcsFieldNames`, `KibanaLogField` → `EcsField`, `AutoCloseableKibanaLogField` → `AutoCloseableEcsField`, `KibanaLogContext` → `MdcLogContext`
- **`HttpException`** now uses `jakarta.ws.rs.core.Response.Status` instead of Spring's `HttpStatus`
- **`JpaSearchSpecification`** now extends `BaseSearchSpecification` from `jframe-core`
- **All Spring modules** now transitively depend on `jframe-core`
- **Span error recording** — replaced manual error attributes with `span.recordException()` (OpenTelemetry best practice)
- **Span lifecycle logging** — downgraded from `debug` to `trace` level to reduce noise in production
- **Test framework** — migrated from AssertJ to Hamcrest across all modules
- **Dependency upgrades** — Spring Boot 4.0.1→4.0.3, OpenTelemetry 2.23.0→2.26.1, PMD 7.19.0→7.23.0, Checkstyle 12.3.0→13.4.0, Lombok plugin 9.1.0→9.2.0, Spotless 8.1.0→8.2.1, CycloneDX 3.1.0→3.2.0, NMCP 1.2.1→1.4.4, Gradle wrapper 9.3.0→9.4.0
- **Removed 10+ redundant dependencies** — cleaned up unused transitive deps and dead properties from `gradle.properties`

### Removed
- **`HttpStatusCode`** enum — replaced by `jakarta.ws.rs.core.Response.Status` (framework-independent, standard Jakarta API)
- **`SpringHttpStatus`** / **`QuarkusHttpStatus`** adapters — no longer needed after `HttpStatusCode` removal
- **`KibanaLogFields`**, **`KibanaLogFieldNames`**, **`KibanaLogContext`**, **`AutoCloseableKibanaLogField`** — replaced by ECS-named equivalents
- **`OpenTelemetryConstants`** class (from `jframe-spring-otlp`) — merged into shared `EcsFieldNames` in `jframe-core`
- **Old `starter-*` module directories** — replaced by `jframe-spring/*` and `jframe-quarkus/*`
- **Legacy documentation** — removed `architecture.md`, `caching.md`, `exception-handling.md`, `logging.md`, `validation.md`, `java-guide.md`, `ci.md`, `gradle-wrapper-update.md`, `maven-central-publishing-guide.md`, `starter-*.md`; replaced with per-framework guides
- **48 trivial tests** — removed constant assertions, annotation metadata checks, instanceOf hierarchy tests, and trivial toString tests
- **AssertJ dependency** — replaced by Hamcrest

### Migration
See the [Spring Migration Guide](../../docs/migration/1.0.0-spring-modules.md) for upgrade instructions.

---

## [0.9.0] — 2026-01-21

### Added
- Rate limit exception handling (`RateLimitExceededException`, HTTP 429 response)
- Rate limit error response enricher with `X-RateLimit-*` headers

---

## [0.8.0] — 2026-01-21

### Added
- Request-scoped entity cache (`RequestScopedCache<K, V>`) to prevent duplicate database queries within a single HTTP request

### Changed
- Upgraded Gradle wrapper to 9.3.0

---

## [0.7.0] — 2026-01-05

### Fixed
- Sort field-to-column mapping in search metadata — sort fields now correctly resolve to database column names

---

## [0.6.0] — 2026-01-03

### Fixed
- Changelog generation workflow improvements
- Inverse predicate enhancement for search specifications

---

## [0.5.0] — 2026-01-02

### Added
- Inverse search logic — prefix search values with `!` to negate predicates
- Automated changelog generation workflow

---

## [0.4.0] — 2025-12-31

### Added
- Multi-column fuzzy search (`MULTI_COLUMN_FUZZY` search type) — search across multiple database columns with a single query term
- Changelog CI workflow for automated release notes

### Changed
- Improved error response formatting for validation errors

---

## [0.3.0] — 2025-12-28

### Added
- Jackson ObjectMapper configuration with sensible defaults (camelCase, no pretty-print, always-include)

### Changed
- Dependency updates across all modules
- Upgraded Gradle wrapper to 9.2.1

---

## [0.2.0] — 2025-12-02

### Added
- CI/CD pipeline with GitHub Actions for build, test, and Maven Central publishing

### Changed
- Upgraded Gradle wrapper to 9.2.0
