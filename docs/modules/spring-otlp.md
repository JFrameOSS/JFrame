# jframe-spring-otlp

OpenTelemetry distributed tracing, method instrumentation, and HTTP client tracing for Spring Boot.

## Dependency versions

This module does not version any `io.opentelemetry:*` coordinate. Spring Boot's platform owns the
OpenTelemetry API, context, SDK and exporters; JFrame pins only the artifacts Spring Boot does not
manage — the instrumentation starter and the semantic conventions library — and pins them to the
release train targeting the API version Spring Boot pins.

Do not import `opentelemetry-instrumentation-bom` in your build. It manages the same coordinates as
Spring Boot's platform, and the resulting conflict fails at runtime with
`NoClassDefFoundError` rather than at build time. See [Compatibility](../getting-started.md#compatibility).

Non-W3C propagation formats (`b3`, `jaeger`, `ottrace`) need an explicit, unversioned
`io.opentelemetry:opentelemetry-extension-trace-propagators` dependency. W3C `traceparent` and
`baggage` are built in.

## Setup

```yaml
jframe:
  otlp:
    disabled: false                    # false enables tracing (default: true)
    url: http://localhost:4318         # OTLP collector endpoint
    exporter: otlp                     # otlp, jaeger, or zipkin
    sampling-rate: 1.0                 # 0.0 to 1.0
    timeout: 10s                       # Export timeout
    sampler-type: parentbased_traceidratio  # Trace sampler (default)
    excluded-methods:
      - health
      - actuator
      - ping
      - status
      - info
      - metrics
    # Per-signal toggles (all default true):
    traces.enabled: true
    metrics.enabled: true
    logs.enabled: true
    # excluded-resource-attributes defaults to process.command_args,process.command_line,process.executable.path
```

JFrame maps `jframe.otlp.*` to OpenTelemetry SDK properties (`otel.*`) automatically. The bundled `jframe-properties.yml` configures W3C TraceContext propagation, exporter settings, and instrumentation flags. The `otel.{traces,metrics,logs}.exporter` properties (set to `none` when a signal is disabled) are contributed by an `EnvironmentPostProcessor`, not from `jframe-properties.yml`.

### Auto-instrumentation defaults

JFrame enables these OpenTelemetry Java Starter instrumentations via `jframe-properties.yml`:

| Instrumentation | Property | Default |
|----------------|----------|---------|
| JDBC | `otel.instrumentation.jdbc.enabled` | `true` |
| Spring WebMVC | `otel.instrumentation.spring-webmvc.enabled` | `true` |
| Spring Web (RestTemplate) | `otel.instrumentation.spring-web.enabled` | `true` |
| Kafka | `otel.instrumentation.kafka.enabled` | `true` |
| MongoDB | `otel.instrumentation.mongo.enabled` | `true` |
| R2DBC | `otel.instrumentation.r2dbc.enabled` | `true` |
| Logback MDC | `otel.instrumentation.logback-mdc.enabled` | `true` |
| Logback Appender | `otel.instrumentation.logback-appender.enabled` | follows `jframe.otlp.logs.enabled` (`true`) |

Override any in `application.yml`:

```yaml
otel:
  instrumentation:
    kafka:
      enabled: false
```

## Automatic tracing

`TracingAspect` automatically creates spans for public methods in `@Service`, `@Controller`, `@RestController`, and `@Traced` classes. It is active when `jframe.otlp.disabled=false`.

```java
@Service
public class OrderService {
    public Order createOrder(CreateOrderRequest req) {
        // Span "OrderService.createOrder" created automatically
        // Attributes: service.name, service.method, enduser.id, transaction.id, request.id
    }
}
```

**Excluded methods:** getters, setters, `is*()`, `toString()`, `hashCode()`, `equals()`, and method names listed in `excluded-methods`.

### Trace custom classes

```java
@Traced
@Component
public class PaymentGateway {
    public void charge(Payment payment) {
        // Automatically traced
    }
}
```

## Execution timing

Log method duration without creating OTEL spans:

```java
@Service
public class ReportService {
    @LogExecutionTime
    public Report generate() {
        // Logs: [Execution Timer] Method 'generate' took 1234ms
    }
}
```

## HTTP client tracing

### RestTemplate

```java
@Bean
public RestTemplate restTemplate(HttpFilter httpFilter) {
    RestTemplate rt = new RestTemplate();
    rt.getInterceptors().add(
        httpFilter.getRequestInterceptor("payment-service")
    );
    return rt;
}
```

### WebClient

Add `spring-boot-starter-webflux` to your dependencies. The `ReactiveHttpFilter` bean exists only when WebFlux is present.

```java
@Bean
public WebClient webClient(ReactiveHttpFilter reactiveHttpFilter) {
    return WebClient.builder()
        .filter(reactiveHttpFilter.getExchangeFilter("user-service"))
        .build();
}
```

Both create CLIENT spans with attributes: `peer.service`, request/response details, error status. Transaction and request IDs are propagated via headers.

- Called services appear under the client span, in the same trace.
- `WebClient` replaces an existing `traceparent` header.
- A failed `WebClient` call ends its span with an error. A cancelled call ends it without error status.
- The `WebClient` span ends when the response headers arrive, so a later body failure isn't marked on it.
- Code running after a `WebClient` response finds the call's transaction and request IDs in the MDC only if the thread already had them. The response log has them.
- The client span is current while a `RestClient` or `RestTemplate` call executes. For `WebClient`, only on the subscribing thread until `subscribe` returns, not on Netty threads.
- `HttpFilter` and `ReactiveHttpFilter` request logs, and span query attributes, have [URL secrets masked](core.md#log-masking). Span queries are recorded as sent (`a%26b`).
- Response bodies are streamed to the caller, with or without logging.
- With `DEBUG` on for `io.github.jframe.logging.HttpLogger`, a `RestClient` or `RestTemplate` response is logged once its body is read or the response is closed.
- A `WebClient` response is logged once the body has been read, released, cancelled or has failed. It isn't logged if the body is never subscribed to.
- A shortened body ends in `... [TRUNCATED: N bytes]`, a cancelled one in `... [CANCELLED: N bytes read]`.
- Body read errors reach the caller unchanged and aren't recorded on the span. `WebClient` response cookies are kept when logging is on.

> **Warning:** `jframe.logging.response-length` defaults to `-1` (unlimited), so with `DEBUG` on the whole response body is kept in memory. Set a limit for large bodies.

## User identity

`UserIdentityFilter` adds the authenticated user and roles to the MDC (`user.name`, `user.roles`). It is on by default. For its order and toggle, see [Filters](../configuration.md#filters).

## Trace IDs with export off

With `jframe.otlp.traces.enabled=false`, you still get trace IDs. This depends on the `OpenTelemetry` bean from the OpenTelemetry starter. If you define your own `OpenTelemetry` bean, add your own span processor to it.

## Trace ID in error responses

When tracing is enabled, `TracingResponseEnricher` adds `traceId` and `spanId` as extension members to error response Problem Details:

```json
{
  "title": "Internal Server Error",
  "status": 500,
  "detail": "Internal server error",
  "instance": "/api/users",
  "errorCode": "INTERNAL_SERVER_ERROR",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "spanId": "00f067aa0ba902b7"
}
```

Error spans also record the exception via OpenTelemetry's `recordException`, along with HTTP attributes (uri, method, status, content-type).

In recorded exception messages and stack traces, user info and sensitive query values in `scheme://` URLs are [masked](core.md#log-masking). JFrame's own log lines that quote an exception message mask it the same way. The thrown exception is unchanged. Relative URLs and secrets in paths or fragments aren't masked.

> **Warning:** exceptions logged as a throwable, including their stack traces, are **not** masked in application logs or in logs exported over OTLP.

## Traced HTTP client

`TracedRestClientFactory` returns a `RestClient.Builder` with tracing, TLS, timeouts and a `User-Agent: <application name>/<version>` header:

```java
RestClient orders = tracedRestClientFactory
    .builder("orders", Duration.ofSeconds(2), Duration.ofSeconds(10))
    .baseUrl("https://orders.example.com")
    .build();
```

- Pass `TlsOptions` as fourth argument to change trust; the default is the JVM trust store.
- Timeouts must be positive, otherwise `IllegalArgumentException`.
- Starts from a copy of your `RestClient.Builder` bean if there is one. Its request factory and `User-Agent` are replaced.
- Each builder has its own connection pool: build one client per service and reuse it.
- Ignores JVM and environment proxy settings.
- Define your own `TracedRestClientFactory` bean to replace it.

> **Note:** if OpenTelemetry's own Spring Web instrumentation also instruments your builder, calls may get two spans. Set `otel.instrumentation.spring-web.enabled=false` to avoid that.

### Guarding outbound addresses

When users can supply URLs that your server fetches, pass an [`OutboundAddressGuard`](core.md#outbound-address-guard). It is opt-in; clients without a guard are unchanged.

```java
OutboundAddressGuard guard = OutboundAddressGuard.create("10.20.0.0/16");

RestClient partners = tracedRestClientFactory
    .builder("partner", Duration.ofSeconds(2), Duration.ofSeconds(10), TlsOptions.defaultTrustStore(), guard)
    .build();
```

**Not protected:**

- Calls through an HTTP proxy.
- Calls through a NAT64 gateway using your organisation's own prefix.
- Schemes and ports: restrict these yourself.

On a guarded builder, `requestFactory(...)` throws `IllegalStateException`, also on clones, inside `apply(...)` and after `RestClient.mutate()`. `MockRestServiceServer.bindTo(builder).build()` therefore throws too. In tests, use the `builder(...)` overload without a guard.

Internal, reserved and cloud metadata addresses are refused unless allowed; see the [address rules](core.md#outbound-address-guard). Redirect targets are checked too. A refusal is an `OutboundAddressRefusedException`, which `RestClient` wraps in `ResourceAccessException`; its message names the host, not the resolved address.

`HttpClientSSLFactory.createRequestFactory(options, connectTimeout, readTimeout, guard)` gives the same protection with `Duration` timeouts. It can't stop you from replacing that factory on your own client.

## SSL/TLS client factory

Create SSL-enabled RestTemplate request factories:

```java
@Autowired
private HttpClientSSLFactory sslFactory;

// Verified TLS with JVM default trust store (recommended)
HttpComponentsClientHttpRequestFactory factory =
    sslFactory.createRequestFactory(TlsOptions.defaultTrustStore(), 10, 30);

// Verified TLS with custom truststore file
sslFactory.createRequestFactory(TlsOptions.customTrustStore(truststorePath, password), 10, 30);

// Verified TLS with a Spring Boot SSL bundle
sslFactory.createRequestFactory(TlsOptions.sslBundle(sslBundles.getBundle("otlp")), 10, 30);

// Trust-all (development only — NOT for production!)
sslFactory.createRequestFactory(TlsOptions.trustAll(), 10, 30);
```

Parameters: `TlsOptions options`, `connectTimeoutSeconds` (connect and connection-request timeout), `readTimeoutSeconds`. The same method takes both timeouts as `Duration`:

```java
sslFactory.createRequestFactory(TlsOptions.defaultTrustStore(), Duration.ofSeconds(10), Duration.ofSeconds(30));
```

Zero disables a timeout; negative values are rejected. These clients ignore JVM and environment proxy settings.
