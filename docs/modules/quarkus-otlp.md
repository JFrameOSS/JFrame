# jframe-quarkus-otlp

OpenTelemetry distributed tracing with CDI interceptors, W3C trace propagation, and outbound HTTP tracing for Quarkus applications.

## Setup

> **Breaking change:** `jframe.otlp.disabled` now defaults to `true` on Quarkus (previously `false`). If your application relied on telemetry being active by default, you must now set `jframe.otlp.disabled=false` explicitly.

```properties
# application.properties
jframe.otlp.disabled=false
jframe.otlp.url=http://localhost:4318
jframe.otlp.exporter=otlp
jframe.otlp.sampling-rate=1.0
jframe.otlp.timeout=10s
jframe.otlp.excluded-methods=health,actuator,ping,status,info,metrics
jframe.otlp.sampler-type=parentbased_traceidratio
# Per-signal toggles (all default true):
jframe.otlp.traces.enabled=true
jframe.otlp.metrics.enabled=true
jframe.otlp.logs.enabled=true
# excluded-resource-attributes defaults to process.command_args,process.command_line,process.executable.path
```

Requires `quarkus-opentelemetry` extension on your classpath.

## Method tracing with `@Traced`

CDI interceptor that creates an OTEL span around each intercepted method:

```java
@ApplicationScoped
public class OrderService {
    @Traced
    public Order createOrder(CreateOrderRequest req) {
        // Span "OrderService.createOrder" created automatically
    }
}
```

Apply at class level to trace all public methods:

```java
@ApplicationScoped
@Traced
public class PaymentService {
    public void charge(Payment p) { /* traced */ }
    public void refund(Payment p) { /* traced */ }
}
```

## Outbound HTTP tracing

`OutboundTracingFilter` creates CLIENT spans and injects W3C `traceparent` headers for outbound JAX-RS client calls:

```java
@RegisterRestClient
@RegisterProvider(OutboundTracingFilter.class)
public interface PaymentClient {
    @POST @Path("/charges")
    ChargeResult charge(ChargeRequest req);
}
```

Span attributes: `peer.service`, `ext.response.status_code`. Spans marked as ERROR for status >= 400.

### W3C Trace Context format

```
traceparent: 00-{traceId}-{spanId}-01
```

Quarkus OTEL extension auto-extracts inbound `traceparent` headers.

## Trace ID in error responses

`TracingEnricher` adds `traceId` and `spanId` as extension members to error response Problem Details and enriches the OTEL span with error details:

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

Consumers of this API can also read the W3C `traceparent` header in response headers, which contains the same trace ID in standard format.

Error span attributes: `error=true`, `error.type`, `error.message`, `http.status_code`, `http.method`, `http.uri`. The query attribute is recorded as sent, with [secrets masked](core.md#log-masking).

In recorded exception messages and stack traces, user info and sensitive query values in `scheme://` URLs are [masked](core.md#log-masking). JFrame's own log lines that quote an exception message mask it the same way. The thrown exception is unchanged. Relative URLs and secrets in paths or fragments aren't masked.

> **Warning:** exceptions logged as a throwable, including their stack traces, are **not** masked in application logs or in logs exported over OTLP.

## Auto-instrumentation defaults

JFrame configures Quarkus OpenTelemetry auto-instrumentation via `microprofile-config.properties`:

| Instrumentation | Enabled | Property |
|----------------|---------|----------|
| JDBC | ✅ | `quarkus.datasource.jdbc.telemetry=true` |
| RESTEasy (server) | ✅ | `quarkus.otel.instrument.resteasy=true` |
| RESTEasy (client) | ✅ | `quarkus.otel.instrument.resteasy-client=true` |
| gRPC | ✅ | `quarkus.otel.instrument.grpc=true` |
| Messaging (Kafka/RabbitMQ) | ✅ | `quarkus.otel.instrument.messaging=true` |
| Vert.x HTTP | ✅ | `quarkus.otel.instrument.rest=true` |

Override any in your `application.properties`:

```properties
quarkus.otel.instrument.grpc=false
```

### SDK property mappings

JFrame sets these SDK properties automatically:

| JFrame property | SDK property | Notes |
|----------------|-------------|-------|
| `jframe.otlp.sampler-type` | `quarkus.otel.traces.sampler` | Default changed from `traceidratio` to `parentbased_traceidratio`. |
| `jframe.otlp.excluded-resource-attributes` | `otel.resource.disabled.keys` | Plain `otel.` prefix, not `quarkus.otel.`. |
| `jframe.otlp.{traces,metrics,logs}.enabled=false` | `otel.{signal}.exporter=none` | Applied by `AutoConfiguredOpenTelemetrySdkBuilderCustomizer`. |

The `service.environment` resource attribute is also set from `jframe.application.environment` (same as Spring).

## Build-time auto-tracing

The `jframe-quarkus-otlp-deployment` module includes a Quarkus build-time processor (`OtlpProcessor`) that auto-adds `@Traced` to all public methods of `@ApplicationScoped` beans via Jandex bytecode transformation. Your services get tracing without manual annotation.

**Excluded from auto-tracing:** Framework packages (`io.quarkus.*`, `io.smallrye.*`, `jakarta.*`, `io.github.jframe.*`, etc.), static methods, constructors, and methods already annotated.

## Known issues

Quarkus 3.40.2.1 supplies `opentelemetry-api` 1.62.0, affected by [CVE-2026-118259](https://github.com/open-telemetry/opentelemetry-java/security/advisories/GHSA-ccrj-gw8r-854m) (medium, availability only). Crafted `tracestate` headers cost CPU. Version 1.67.0 fixes it. Quarkus 4.0.2 ships 1.67.0, but JFrame doesn't support Quarkus 4 yet.

Workaround, which lowers the cost per request but doesn't remove the risk:

- Remove or limit `tracestate` at the ingress, or
- Lower `quarkus.http.limits.max-header-size` (default `20K` for all headers together).

## Authentication utility

`QuarkusAuthenticationUtil` resolves the authenticated subject from Quarkus `SecurityIdentity`:

```java
@Inject QuarkusAuthenticationUtil authUtil;

String user = authUtil.getAuthenticatedSubject();
// Returns: principal name, "ANONYMOUS", or "INCOMPLETE"
```

Safe when Quarkus Security is not configured — no exceptions thrown.
