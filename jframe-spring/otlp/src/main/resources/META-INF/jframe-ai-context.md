# jframe-spring-otlp — AI Context

> Spring Boot OpenTelemetry tracing module. AOP-based auto-instrumentation, span management, and OTLP exporter configuration.

## Auto-Instrumentation

`TracingAspect` — `@Aspect` auto-traces methods in `@Service`, `@Controller`, `@RestController`, and `@Traced` classes, when `jframe.otlp.disabled=false`.

**Auto-excluded methods:** `get*()`, `set*()`, `is*()`, `toString()`, `hashCode()`, `equals(..)`.
**Configurable exclusions:** `jframe.otlp.excluded-methods` (default: health, actuator, ping, status, info, metrics).

### Span Attributes

| Attribute | Source |
|-----------|--------|
| `service.name` | Resolved class name (proxy suffixes stripped) |
| `service.method` | Method name |
| `enduser.id` | User name from MDC, else `ANONYMOUS` |
| `transaction.id` | Transaction ID from MDC |
| `request.id` | Request ID from MDC |

### @Traced Annotation

`ElementType.TYPE` only (class-level). Classes annotated with `@Service`/`@Controller`/`@RestController` are auto-traced without needing `@Traced`.

## Configuration Properties

Prefix: `jframe.otlp` (OpenTelemetryProperties)

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `disabled` | boolean | `true` | Disable tracing |
| `url` | String | `http://localhost:4318` | OTLP endpoint |
| `timeout` | String | `10s` | Export timeout (pattern: `\d+[smh]`) |
| `exporter` | String | `otlp` | Exporter type: otlp, jaeger, zipkin |
| `samplingRate` | double | `1.0` | Trace sampling rate (0.0–1.0) |
| `excludedMethods` | Set | health, actuator, ping, status, info, metrics | Methods to exclude |
| `samplerType` | — | `parentbased_traceidratio` | Sampler (`sampler-type`) |
| `excludedResourceAttributes` | Set | `process.command_args`, `process.command_line`, `process.executable.path` | Resource attributes not exported |
| `traces.enabled`, `metrics.enabled`, `logs.enabled` | boolean | `true` | Per-signal export |

## Auto-Configuration

`OpenTelemetryAutoConfiguration` — registers `Tracer`, `TracingAspect`, `SpanManager` and `TracingResponseEnricher` when `jframe.otlp.disabled=false`. `HttpFilter`, `HttpClientSSLFactory`, `TracedRestClientFactory`, `@LogExecutionTime` and `UserIdentityFilter` do not depend on it.

**Default config in jframe-properties.yml:**
- Auto-instrumentation: JDBC, spring-web, spring-webmvc, kafka, mongo, r2dbc, logback-mdc

## Outbound HTTP Tracing

`HttpFilter` — provides tracing interceptors for outbound HTTP calls:

```java
@Bean
public RestTemplate restTemplate(HttpFilter httpFilter) {
    RestTemplate rt = new RestTemplate();
    rt.getInterceptors().add(httpFilter.getRequestInterceptor("order-service"));
    return rt;
}

@Bean
public WebClient webClient(ReactiveHttpFilter reactiveHttpFilter) {
    return WebClient.builder()
        .filter(reactiveHttpFilter.getExchangeFilter("payment-service"))
        .build();
}
```

`ReactiveHttpFilter` — for `WebClient`. Add `spring-boot-starter-webflux` yourself; the bean exists only when WebFlux is present.

`SpanManager` — creates/enriches outbound spans with attributes: `peer.service`, HTTP method/URI, response status.

`WebClient`: the span ends when response headers arrive (later body failures not marked). Call's transaction/request ids are not left in the MDC after the response.

The client span is current during a `RestClient`/`RestTemplate` call; for `WebClient` only on the subscribing thread until `subscribe` returns.

`HttpFilter`/`ReactiveHttpFilter` mask URL secrets in request logs and span query attributes (recorded as sent).

With `HttpLogger` on DEBUG, response bodies are streamed, not buffered. `RestClient`/`RestTemplate`: logged once the body is read or the response closed. `WebClient`: once the body is read, released, cancelled or failed, never if not subscribed. Cut to `jframe.logging.response-length`: `... [TRUNCATED: N bytes]`, `... [CANCELLED: N bytes read]`. Body read errors are not recorded on the span. **Warning:** `-1` (default) keeps the whole body in memory; set a limit for large bodies.

Exceptions recorded on spans have user info and sensitive query values masked in `scheme://` URLs (message and stack trace; thrown exception unchanged). JFrame's own log lines quoting exception messages mask them too. Not masked: relative URLs, paths, fragments. **Exceptions logged as a throwable, including stack traces, are NOT masked in application logs or OTLP log export.**

## Error Response Enrichment

`TracingResponseEnricher` — adds trace/span IDs to error responses, records exceptions on current span with HTTP attributes.

## User identity filter

`UserIdentityFilter` — tags `user.name` and `user.roles` in MDC. `jframe.logging.filters.user-identity.enabled` (default `true`), `.order` (default `100`).

## Execution Timer

```java
// Spring only
@LogExecutionTime
public void slowMethod() { ... }
// Logs: [Execution Timer] Method 'slowMethod' took 123ms
```

## Security

`AuthenticationUtil` — static method `getAuthenticatedSubject()` returns user name from Spring Security, or `ANONYMOUS`/`INCOMPLETE`.

## SSL Factory

`HttpClientSSLFactory.createRequestFactory(TlsOptions options, connectTimeout, readTimeout)` — creates `HttpComponentsClientHttpRequestFactory`; timeouts in whole seconds or as `Duration`. `TlsOptions`: `defaultTrustStore()` (JVM cacerts, verified), `customTrustStore(path, password)`, `sslBundle(bundle)`, `trustAll()` (dev only). Zero disables a timeout; negative values are rejected. Ignores JVM and environment proxy settings.

## Traced HTTP client

`TracedRestClientFactory.builder(serviceName, Duration connectTimeout, Duration readTimeout[, TlsOptions])` — returns a `RestClient.Builder` with tracing, verified TLS, positive timeouts and `User-Agent: <name>/<version>`. Build one client per service and reuse it. Ignores JVM and environment proxy settings.


**Outbound address guard** (opt-in, for user-supplied URLs): `builder(serviceName, connectTimeout, readTimeout, TlsOptions, OutboundAddressGuard)` or `HttpClientSSLFactory.createRequestFactory(TlsOptions, Duration, Duration, OutboundAddressGuard)`. Address rules: jframe-core.

- **Not protected:** calls through an HTTP proxy, a NAT64 gateway with an organisation's own prefix, your own client after replacing a `createRequestFactory` factory. Schemes and ports unrestricted.
- On a guarded builder `requestFactory(...)` throws `IllegalStateException` (also on clones, in `apply(...)`, after `RestClient.mutate()`), so `MockRestServiceServer.bindTo(builder).build()` throws; tests use the overload without a guard.
- Redirect targets are checked. Refusal: `OutboundAddressRefusedException`, wrapped by `RestClient` in `ResourceAccessException`.
