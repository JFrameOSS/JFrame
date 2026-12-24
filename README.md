<div align="center">

# JFrame

**Enterprise-grade utilities for Spring Boot and Quarkus applications**

[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](https://www.apache.org/licenses/LICENSE-2.0)
[![Spring Boot](https://img.shields.io/badge/spring--boot-4.2.1-brightgreen.svg?logo=springboot)](https://spring.io/projects/spring-boot)
[![Quarkus](https://img.shields.io/badge/quarkus-3.40.2.1-blue.svg?logo=quarkus&logoColor=white)](https://quarkus.io/)
[![Java](https://img.shields.io/badge/java-21-orange.svg?logo=openjdk&logoColor=white)](https://openjdk.java.net/projects/jdk/21/)

[Quick start](#quick-start) •
[Documentation](#documentation) •
[Licence](#licence)

</div>

---

JFrame is a Java library for Spring Boot and Quarkus. It provides exception handling, structured ECS logging, paginated search and OpenTelemetry tracing. Both frameworks share one core, `jframe-core`.

## Modules

| Area | Spring Boot | Quarkus |
|------|-------------|---------|
| Filters, exception handling, logging | [`jframe-spring-core`](./docs/modules/spring-core.md) | [`jframe-quarkus-core`](./docs/modules/quarkus-core.md) |
| Search, pagination, SQL logging | [`jframe-spring-jpa`](./docs/modules/spring-jpa.md) | [`jframe-quarkus-jpa`](./docs/modules/quarkus-jpa.md) |
| Tracing | [`jframe-spring-otlp`](./docs/modules/spring-otlp.md) | [`jframe-quarkus-otlp`](./docs/modules/quarkus-otlp.md) |

The shared [`jframe-core`](./docs/modules/core.md) comes with each of them.

## Quick start

You need Java 21 or later.

Spring Boot 4.2:

```kotlin
implementation("io.github.jframeoss:jframe-spring-core:2.0.0")
```

Quarkus 3.40:

```kotlin
implementation("io.github.jframeoss:jframe-quarkus-core:2.0.0")
```

Next, follow [Getting started](./docs/getting-started.md) for all modules and the minimal configuration.

## Documentation

- [Getting started](./docs/getting-started.md): installation, compatibility and features.
- [Configuration reference](./docs/configuration.md): every `jframe.*` property and filter.
- [Upgrade to 2.0.0](./docs/migration/2.0.0-upgrading.md)
- [All migration guides](./docs/migration/README.md)
- [Build and contribute](./docs/README.md#development)

## Licence

Apache License 2.0. See the [licence text](src/dist/license.txt).

---

<div align="center">

**[⭐ Star this repository](https://github.com/JFrameOSS/JFrame) if you find it useful!**

</div>
