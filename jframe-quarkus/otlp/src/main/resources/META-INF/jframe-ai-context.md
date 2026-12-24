# jframe-quarkus-otlp — AI Context

> Quarkus OpenTelemetry tracing module. CDI interceptor-based auto-instrumentation with build-time annotation processing.

## @Traced Annotation

CDI interceptor binding. Target: `TYPE` + `METHOD`. Inherited.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `value()` | String | `""` | Custom span name (empty = `ClassName.methodName`) |
| `recordParameters()` | boolean | `false` | No effect |

```java
@Traced
@ApplicationScoped
public class OrderService {
    public Order processOrder(OrderRequest req) { ... } // auto-traced
}

@Traced("custom-span-name")
public void specialMethod() { ... }
```

## Build-Time Auto-Instrumentation

`OtlpProcessor` (deployment module) auto-adds `@Traced` to public, non-static methods of `@ApplicationScoped` and `@Route` beans at build time.

**Excluded packages:** `io.quarkus.*`, `io.smallrye.*`, `io.vertx.*`, `io.netty.*`, `io.opentelemetry.*`, `org.jboss.*`, `org.hibernate.*`, `org.eclipse.microprofile.*`, `jakarta.*`, `com.fasterxml.*`, `io.github.jframe.*`.

**Method selection:** public + non-static + not already annotated + not constructor/initializer.

## TracingInterceptor

`@Interceptor` at `Priority.LIBRARY_BEFORE`. Uses `GlobalOpenTelemetry.getTracer("jframe-otlp")`.

**Span attributes:** `service.name`, `service.method`, `enduser.id`, `transaction.id`, `request.id`. No spans when `jframe.otlp.disabled=true`.

**Method exclusion:**
- Names: `toString`, `hashCode`, `equals`, `clone`
- Config: `jframe.otlp.excluded-methods` (default: health, actuator, ping, status, info, metrics)

On exception: `span.recordException()`, `span.setStatus(ERROR)`, rethrow. Recorded message and stack trace have user info and sensitive query values masked in `scheme://` URLs (also on `TracingEnricher` and in the interceptor's failure log message; thrown exception unchanged; relative URLs, paths, fragments not masked). **Exceptions logged as a throwable are NOT masked in application logs or OTLP log export.**

## Configuration

Prefix: `jframe.otlp` (OpenTelemetryConfig, `@ConfigMapping`)

| Property | Default | Description |
|----------|---------|-------------|
| `disabled` | `true` | Stops JFrame spans only, not the OTel SDK or auto-instrumentation (`quarkus.otel.sdk.disabled`) |
| `url` | `http://localhost:4318` | OTLP endpoint |
| `timeout` | `10s` | Export timeout |
| `exporter` | `otlp` | No effect |
| `sampler-type` | `parentbased_traceidratio` | No effect; set `quarkus.otel.traces.sampler` |
| `sampling-rate` | `1.0` | Trace sampling (0.0–1.0) |
| `excluded-methods` | `health,actuator,ping,status,info,metrics` | Methods to skip |
| `propagators` | `tracecontext,baggage` | W3C propagators (Quarkus only) |
| `excluded-resource-attributes` | `process.command_args,process.command_line,process.executable.path` | Resource attributes not exported |
| `traces.enabled`, `metrics.enabled`, `logs.enabled` | `true` | Per-signal export |

### Quarkus OTEL Mapping (microprofile-config.properties)

jframe properties are mapped to Quarkus OTEL properties:
- `quarkus.otel.service.name` = `${jframe.application.name}-${jframe.application.environment}`
- `quarkus.otel.exporter.otlp.endpoint` = `${jframe.otlp.url}`
- `quarkus.otel.exporter.otlp.protocol` = `http/protobuf`
- `quarkus.otel.exporter.otlp.compression` = `gzip`
- `quarkus.otel.exporter.otlp.timeout` = `${jframe.otlp.timeout}`
- `quarkus.otel.propagators` = `${jframe.otlp.propagators}`
- `quarkus.otel.traces.sampler` = `parentbased_traceidratio`
- `quarkus.otel.traces.sampler.arg` = `${jframe.otlp.sampling-rate}`

## Auto-Instrumented Libraries

| Library | Property | Default |
|---------|----------|---------|
| JDBC | `quarkus.datasource.jdbc.telemetry` | `true` |
| REST server | `quarkus.otel.instrument.resteasy` | `true` |
| REST client | `quarkus.otel.instrument.resteasy-client` | `true` |
| gRPC | `quarkus.otel.instrument.grpc` | `true` |
| Messaging | `quarkus.otel.instrument.messaging` | `true` |
| Vert.x HTTP | `quarkus.otel.instrument.rest` | `true` |

## Error Enrichment

`TracingEnricher` — adds trace/span IDs to error responses, records exception on span with HTTP attributes (path, query with secrets masked, method, status, content-type). Trace context propagation uses the W3C `traceparent` header.

## User identity filter

`UserIdentityFilter` (`@Priority(250)`) — tags `user.name` and `user.roles` in MDC. `jframe.logging.filters.user-identity.enabled` (default `true`).

## Security

`QuarkusAuthenticationUtil` — resolves authenticated subject from `SecurityIdentity`. Returns `ANONYMOUS` if not authenticated, `INCOMPLETE` if principal name blank. Safe when Quarkus Security not configured.
