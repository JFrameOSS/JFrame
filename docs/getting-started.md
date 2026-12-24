# Getting Started with JFrame

JFrame is a Java library for **Spring Boot** and **Quarkus**. It handles HTTP logging, exception handling, JPA search and pagination, and OpenTelemetry tracing.

## Architecture

```
┌─────────────────────────────────────────────────┐
│                  jframe-core                     │
│  Exceptions · Validation · Search · Logging MDC  │
├────────────────────┬────────────────────────────┤
│   Spring Adapters  │     Quarkus Adapters       │
│  ┌──────────────┐  │  ┌──────────────────────┐  │
│  │ spring-core  │  │  │   quarkus-core       │  │
│  │ spring-jpa   │  │  │   quarkus-jpa        │  │
│  │ spring-otlp  │  │  │   quarkus-otlp       │  │
│  └──────────────┘  │  └──────────────────────┘  │
└────────────────────┴────────────────────────────┘
```

All modules share `jframe-core` (pulled in transitively). You never need to depend on it directly.

## Installation

You need Java 21 or later. Add the `core` module. `jpa` and `otlp` are optional.

### Spring Boot

```kotlin
// build.gradle.kts
dependencies {
    implementation("io.github.jframeoss:jframe-spring-core:2.0.0")
    implementation("io.github.jframeoss:jframe-spring-jpa:2.0.0")   // optional
    implementation("io.github.jframeoss:jframe-spring-otlp:2.0.0")  // optional
}
```

### Quarkus

```kotlin
// build.gradle.kts
dependencies {
    implementation("io.github.jframeoss:jframe-quarkus-core:2.0.0")
    implementation("io.github.jframeoss:jframe-quarkus-jpa:2.0.0")   // optional
    implementation("io.github.jframeoss:jframe-quarkus-otlp:2.0.0")  // optional
}
```

### Maven

```xml
<dependency>
    <groupId>io.github.jframeoss</groupId>
    <artifactId>jframe-spring-core</artifactId>
    <version>2.0.0</version>
</dependency>
```

Use `jframe-quarkus-core` for Quarkus. Replace `core` with `jpa` or `otlp` for the other modules.

## Compatibility

Each JFrame minor targets one framework minor. Use a matching row.

| JFrame | Spring Boot | Quarkus | Java |
| --- | --- | --- | --- |
| 2.0.x | 4.2.x | 3.40.x | 21+ |
| 1.9.x | 4.1.x | 3.40.x | 21+ |

On Spring, JFrame does not version the OpenTelemetry API and SDK. Spring Boot's platform does. The instrumentation artifacts JFrame pins match that API version. Mixing rows causes version conflicts.

## Minimal configuration

### Spring Boot (`application.yml`)

```yaml
jframe:
  application:
    name: my-service
    group: com.example
    version: 1.0.0
```

### Quarkus (`application.properties`)

```properties
jframe.application.name=my-service
jframe.application.group=com.example
jframe.application.version=1.0.0
```

Set all three. If you omit one, the application still starts and reports `--- UNSET ---`.

Exception handling is on by default. So are the request duration and request/response logging filters. Request and transaction ID filters are off. See [Filters](configuration.md#filters).

## What you get out of the box

| Feature | Spring module | Quarkus module |
|---------|---------------|----------------|
| Request and transaction ID tracking (opt-in) | `spring-core` | `quarkus-core` |
| HTTP request and response logging | `spring-core` | `quarkus-core` |
| Sensitive field masking | `spring-core` | `quarkus-core` |
| Exception handling (RFC 9457 Problem Details) | `spring-core` | `quarkus-core` |
| OpenAPI error response schemas | `spring-core` | `quarkus-core` |
| Validation (`Validator`, `ValidationResult`) | `spring-core` | `quarkus-core` |
| Request-scoped caching | `spring-core` | `quarkus-core` |
| Scheduled task context propagation | `spring-core` | `quarkus-core` |
| JPA search specifications | `spring-jpa` | `quarkus-jpa` |
| Paginated search with sorting | `spring-jpa` | `quarkus-jpa` |
| SQL query logging | `spring-jpa` | `quarkus-jpa` |
| OpenTelemetry spans (`@Traced`) | `spring-otlp` | `quarkus-otlp` |
| Build-time `@Traced` for `@ApplicationScoped` beans | None | `quarkus-otlp` |
| Method timing (`@LogExecutionTime`) | `spring-otlp` | None |
| Outbound HTTP tracing | `spring-otlp` | `quarkus-otlp` |
| Trace ID in error responses | `spring-otlp` | `quarkus-otlp` |

## Module documentation

- **Spring:** [Core](modules/spring-core.md) · [JPA](modules/spring-jpa.md) · [OTLP](modules/spring-otlp.md)
- **Quarkus:** [Core](modules/quarkus-core.md) · [JPA](modules/quarkus-jpa.md) · [OTLP](modules/quarkus-otlp.md)
- **Shared:** [Core library](modules/core.md) · [Configuration reference](configuration.md)
- **Migration:** [Upgrade to 2.0.0](migration/2.0.0-upgrading.md) · [All guides](migration/README.md) · [Spring 0.9.x → 1.0.0](migration/1.0.0-spring-modules.md) · [ECS naming convention](migration/1.0.0-ecs-naming-convention.md)
