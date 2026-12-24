# JFrame Documentation

JFrame is a Java library for Spring Boot and Quarkus applications. It provides HTTP request/response logging, exception handling, ECS-structured logging, a JPA search framework, and OpenTelemetry tracing for both frameworks.

## Start here

| Document | What it covers |
|----------|----------------|
| [Getting Started](./getting-started.md) | Installation, compatibility, minimal configuration, features |
| [Configuration Reference](./configuration.md) | Every `jframe.*` property, filter toggles, OTEL mapping, MDC fields |
| [Upgrading to 2.0.0](./migration/2.0.0-upgrading.md) | Upgrade checklist for the current release |

## Modules

Framework-agnostic:

| Document | Artifact |
|----------|----------|
| [Core API](./modules/core.md) | `jframe-core`: exceptions, validation, search framework, ECS logging |

Spring Boot:

| Document | Artifact |
|----------|----------|
| [Spring Core](./modules/spring-core.md) | `jframe-spring-core`: filters, exception handling, logging, caching |
| [Spring JPA](./modules/spring-jpa.md) | `jframe-spring-jpa`: search specifications, pagination, SQL logging |
| [Spring OTLP](./modules/spring-otlp.md) | `jframe-spring-otlp`: tracing, auto-instrumentation, HTTP client |

Quarkus:

| Document | Artifact |
|----------|----------|
| [Quarkus Core](./modules/quarkus-core.md) | `jframe-quarkus-core`: exception mappers, JAX-RS filters, outbound correlation |
| [Quarkus JPA](./modules/quarkus-jpa.md) | `jframe-quarkus-jpa`: Panache search, repository, page mapping |
| [Quarkus OTLP](./modules/quarkus-otlp.md) | `jframe-quarkus-otlp`: CDI tracing, build-time `@Traced`, auto-instrumentation |

## Migration

See the [migration index](./migration/README.md) for every guide, newest first.

## Conventions

- File names are lowercase kebab-case.
- Module documents are named after their artifact with the `jframe-` prefix dropped, so every file name is unique across the tree.
- Migration guides are prefixed with the release they apply to (`1.5.0-upgrading.md`), so they sort chronologically and the version is visible without opening the file.

## Development

You need Java 21 or later (Temurin recommended). The build targets Java 21 and uses a Java 25 toolchain.

```bash
git clone https://github.com/JFrameOSS/JFrame.git
cd JFrame

./gradlew clean build                          # Build and test all modules
./gradlew spotlessApply checkQualityMain       # Code style and quality checks
./gradlew publishToMavenLocal                  # Install to the local Maven repository
```

Locally, `spotlessApply` runs before every compile. CI turns that off with `-PdisableAutoFormat` and runs `spotlessCheck`. Unformatted code therefore fails the build.

Open an issue or pull request on GitHub. Use [Conventional Commits](https://www.conventionalcommits.org/).

### Project structure

| Path | Contents |
|------|----------|
| `jframe-core/` | Framework-agnostic exceptions, validation, search, ECS logging, tracing utilities |
| `jframe-spring/` | `core`, `jpa` and `otlp` modules |
| `jframe-quarkus/` | `core`, `jpa`, `otlp` and `otlp-deployment` (build-time `@Traced` processor) modules |
| `docs/` | Documentation |
| `src/quality/` | Spotless, SpotBugs, PMD and Checkstyle configuration |
| `src/dist/` | Licence and changelog |

### Continuous integration

`.github/workflows/ci.yml` runs on pushes and pull requests to `master`, `develop`, `release/**` and `hotfix/**`, nightly, and on an `X.Y.Z` tag.

| Gate | What it does |
|------|--------------|
| Formatting | `spotlessCheck -PdisableAutoFormat`, before the build |
| Build and test | `clean build cyclonedxBom`, including PMD, Checkstyle, SpotBugs and CodeNarc |
| Deprecations | Fails on Gradle deprecation warnings missing from `.github/gradle-deprecation-allowlist.txt`. The list holds only third-party plugin warnings. |
| Version drift | On a tag, the tag must match `gradle.properties` and the Gradle coordinates in `README.md` and `docs/getting-started.md` |

Other automation:

- `dependency-updates.yml` reports outdated dependencies weekly.
- `update-gradle-wrapper.yml` opens a wrapper upgrade pull request against `develop`.
- `.github/dependabot.yml` updates GitHub Actions and Gradle dependencies.

Actions are pinned to commit SHAs. Each release publishes to Maven Central and attaches a CycloneDX SBOM to the GitHub release.
