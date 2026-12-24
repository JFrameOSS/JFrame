# Configuration Reference

Complete configuration property reference for all JFrame modules.

## Application properties

Used by all modules. Spring: `application.yml`. Quarkus: `application.properties`.

Set `name`, `group` and `version`. If you omit one, the application still starts with `--- UNSET ---`.

| Property | Default | Description |
|----------|---------|-------------|
| `jframe.application.name` | `--- UNSET ---` | Service name, used in tracing and logs |
| `jframe.application.group` | `--- UNSET ---` | Organisation or namespace |
| `jframe.application.version` | `--- UNSET ---` | Application version |
| `jframe.application.environment` | `dev` | Runtime environment |
| `jframe.application.url` | `http://localhost:8080` | Base URL |

## Logging properties

HTTP logging settings for the Spring and Quarkus core modules.

| Property | Default | Description |
|----------|---------|-------------|
| `jframe.logging.disabled` | `false` | Quarkus: turns off outbound call logging only. No effect on Spring. To turn off other logging, use the [filter toggles](#filters). |
| `jframe.logging.response-length` | `-1` | Body length limit for logs. `-1` is unlimited. See [Body length limit](#body-length-limit). |
| `jframe.logging.exclude-paths` | `/actuator/*` | Path patterns to skip |
| `jframe.logging.fields-to-mask` | `password, keyPassphrase, client_secret, secret` | JSON fields, headers and query parameters to mask ([log masking](modules/core.md#log-masking)). |
| `jframe.logging.allowed-content-types` | `application/json`, `application/graphql+json`, `application/hal+json`, `application/problem+json`, `application/vnd.spring-boot.actuator.v1+json`, `application/vnd.spring-boot.actuator.v3+json`, `application/vnd.spring-cloud.config-server.v2+json`, `application/x-www-form-urlencoded`, `application/xml`, `multipart/form-data`, `text/plain`, `text/xml` | Content types that are logged |
| `jframe.logging.body-excluded-content-types` | `multipart/form-data` | Content types whose body is not logged |

### Body length limit

`jframe.logging.response-length` works on Spring only. The application and client always get the full body.

- Server responses: the limit is in bytes.
- Request bodies and outbound client bodies: the limit is in characters.

With `-1` and `HttpLogger` on `DEBUG`, `RestClient`, `RestTemplate` and `WebClient` response bodies stay in memory. Set a limit for large bodies.

Quarkus does not log server response bodies, so the property has no effect there. Support is planned for 2.1.0.

## Exception handling properties

Error response format and handler configuration. Applies to both Spring and Quarkus core modules.

| Property | Default | Description |
|----------|---------|-------------|
| `jframe.exception.enabled` | `true` | Enable/disable jFrame's global exception handler, enrichers, and OpenAPI error docs. When `false`, jFrame's error handling is off but the rest of jFrame (logging, Jackson, search, OTLP) still works. |
| `jframe.exception.type-base-uri` | *(omitted)* | Base URI for the `type` field in RFC 9457 Problem Details responses. When absent, `type` is omitted (RFC 9457 semantics: `about:blank`). Set this to point to your own error documentation. |

## Datasource properties (Spring)

| Property | Default | Description |
|----------|---------|-------------|
| `jframe.datasource.proxy.enabled` | `true` | Wrap every `DataSource` bean in a SQL-logging `ProxyDataSource` (`jframe-spring-jpa`). |

## Filters

Set properties under `jframe.logging.filters.<filter>`. Lower order or priority runs earlier on the request.

### Spring Boot

Each filter has `enabled` and `order` properties.

| Filter | Module | `enabled` | `order` | What it does |
|--------|--------|-----------|---------|--------------|
| `request-id` | `spring-core` | `false` | `-900` | Generates a request ID |
| `transaction-id` | `spring-core` | `false` | `-800` | Reads or generates a transaction ID |
| `request-response` | `spring-core` | `true` | `-700` | Logs requests and responses at `DEBUG` |
| `request-duration` | `spring-core` | `true` | `-600` | Logs the request duration |
| `user-identity` | `spring-otlp` | `true` | `100` | Adds the authenticated user and roles to the MDC |

### Quarkus

Each filter has an `enabled` property. The JAX-RS `@Priority` is fixed.

| Filter | Module | `enabled` | Priority | What it does |
|--------|--------|-----------|----------|--------------|
| `transaction-id` | `quarkus-core` | `false` | `100` | Reads or generates a transaction ID |
| `request-id` | `quarkus-core` | `false` | `200` | Generates a request ID |
| `user-identity` | `quarkus-otlp` | `true` | `250` | Adds the authenticated user and roles to the MDC |
| `request-duration` | `quarkus-core` | `true` | `300` | Logs the request duration |
| `request-response` | `quarkus-core` | `true` | `400` | Logs requests and responses at `DEBUG`, without response bodies |
| `outbound-correlation` | `quarkus-core` | `false` | `100` (client) | Adds ID headers to outbound calls |
| `outbound-logging` | `quarkus-core` | `false` | `300` (client) | Logs outbound calls |

Response filters run in reverse order.

## OpenTelemetry properties

Applies to both `spring-otlp` and `quarkus-otlp` modules.

| Property | Default | Description |
|----------|---------|-------------|
| `jframe.otlp.disabled` | `true` | Spring: turns telemetry off. Quarkus: turns off JFrame spans only. To stop all Quarkus telemetry, also set `quarkus.otel.sdk.disabled=true`. |
| `jframe.otlp.url` | `http://localhost:4318` | OTLP collector endpoint |
| `jframe.otlp.exporter` | `otlp` | Spring only. Exporter: `otlp`, `jaeger`, `zipkin` |
| `jframe.otlp.sampling-rate` | `1.0` | Sampling rate (0.0–1.0) |
| `jframe.otlp.timeout` | `10s` | Export timeout |
| `jframe.otlp.excluded-methods` | `health, actuator, ping, status, info, metrics` | Method names to exclude from tracing |
| `jframe.otlp.propagators` | `tracecontext,baggage` | Quarkus only. Context propagators |
| `jframe.otlp.sampler-type` | `parentbased_traceidratio` | Spring only. Sampler. Quarkus always uses `parentbased_traceidratio`. |
| `jframe.otlp.excluded-resource-attributes` | `process.command_args,process.command_line,process.executable.path` | Resource attribute keys stripped before export. Excluded by default: `process.command_args` captures the JVM command line, including secrets passed as `-D` flags. OTel semantic conventions mark these keys as Opt-In. `process.pid` and `process.runtime.*` are still exported. Override to re-enable. |
| `jframe.otlp.traces.enabled` | `true` | Enable/disable trace export independently of `jframe.otlp.disabled`. |
| `jframe.otlp.metrics.enabled` | `true` | Enable/disable metric export independently of `jframe.otlp.disabled`. |
| `jframe.otlp.logs.enabled` | `true` | Enable/disable log export independently of `jframe.otlp.disabled`. On Spring this also drives `otel.instrumentation.logback-appender.enabled`, which is what produces the log records in the first place. |

### OTEL SDK mapping

JFrame maps `jframe.otlp.*` to the native OTEL SDK properties for each framework.

**Spring** (`jframe-properties.yml` → `otel.*`):

```yaml
otel:
  sdk.disabled: ${jframe.otlp.disabled}
  service.name: ${jframe.application.name}-${jframe.application.environment}
  propagators: [tracecontext, baggage]
  exporter.otlp:
    endpoint: ${jframe.otlp.url}
    timeout: ${jframe.otlp.timeout}
    protocol: http/protobuf
    compression: gzip
  traces.sampler: ${jframe.otlp.sampler-type}
  traces.sampler.arg: ${jframe.otlp.sampling-rate}
  resource.disabled.keys: ${jframe.otlp.excluded-resource-attributes}
```

`otel.{traces,metrics,logs}.exporter` is set to `none` when the corresponding `jframe.otlp.{signal}.enabled=false`. Otherwise it is set to `jframe.otlp.exporter`. An `EnvironmentPostProcessor` does this at startup. An `otel.*.exporter` value you set yourself wins.

**Quarkus** (`microprofile-config.properties` → `quarkus.otel.*`):

```properties
quarkus.otel.enabled=true
quarkus.otel.service.name=${jframe.application.name}-${jframe.application.environment}
quarkus.otel.propagators=${jframe.otlp.propagators:tracecontext,baggage}
quarkus.otel.exporter.otlp.endpoint=${jframe.otlp.url}
quarkus.otel.exporter.otlp.timeout=${jframe.otlp.timeout}
quarkus.otel.exporter.otlp.protocol=http/protobuf
quarkus.otel.exporter.otlp.compression=gzip
quarkus.otel.traces.exporter=cdi
quarkus.otel.metrics.exporter=cdi
quarkus.otel.logs.exporter=cdi
quarkus.otel.traces.sampler=parentbased_traceidratio
quarkus.otel.traces.sampler.arg=${jframe.otlp.sampling-rate}
otel.resource.disabled.keys=${jframe.otlp.excluded-resource-attributes}
```

`otel.{traces,metrics,logs}.exporter` is set to `none` when the corresponding `jframe.otlp.{signal}.enabled=false`. This is applied by an `AutoConfiguredOpenTelemetrySdkBuilderCustomizer` at startup. `otel.resource.disabled.keys` deliberately uses the plain `otel.` prefix, not `quarkus.otel.`.

## MDC field reference

Fields written to SLF4J MDC by JFrame filters and interceptors. Both Spring and Quarkus use the same ECS field names.

| MDC Key | Written By | Description |
|---------|-----------|-------------|
| `request.id` | Request ID filter, scheduled tasks | Request identifier (UUID) |
| `transaction.id` | Transaction ID filter, scheduled tasks | Business transaction identifier (UUID) |
| `transaction.duration.ms` | Request duration filter | Request processing time in ms |
| `event.duration` | Request duration filter | Same value as `transaction.duration.ms` |
| `trace.id` | OTLP tracing | OpenTelemetry trace ID |
| `span.id` | OTLP tracing | OpenTelemetry span ID |
| `user.name` | User identity filter | Authenticated user |
| `user.roles` | User identity filter | Roles of the user |
| `event.category` | Logging filters | `REQUEST_BODY`, `RESPONSE_BODY`, `CALL_REQUEST_BODY`, `CALL_RESPONSE_BODY`, `CALL_END`, `END` |
| `http.request.method` | Request/response logging | HTTP method |
| `url.path` | Request/response logging | Request path |
| `http.response.status_code` | Request/response logging | HTTP response status |
| `event.outcome` | Spring outbound call logging | `SUCCESS`, `FAILURE` or `TIMEOUT` |

### Logback pattern example

```xml
<pattern>%d{ISO8601} [%thread] %-5level %logger{36} [req=%X{request.id} tx=%X{transaction.id} trace=%X{trace.id}] - %msg%n</pattern>
```

## Spring Boot minimal example

```yaml
jframe:
  application:
    name: order-service
    group: com.example
    version: 1.0.0
  logging:
    fields-to-mask:
      - password
      - creditCard
  otlp:
    disabled: false
    url: http://jaeger:4318
```

## Quarkus minimal example

```properties
jframe.application.name=order-service
jframe.application.group=com.example
jframe.application.version=1.0.0
jframe.logging.fields-to-mask=password,creditCard
jframe.otlp.disabled=false
jframe.otlp.url=http://jaeger:4318
```
