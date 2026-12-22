# ADR-004: Spring Boot 4.2 Foundation, Java 21 LTS, Maven Wrapper & Monorepo Layout

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** Engineering Lead & Product Owner

## Context
Step 3 establishes the backend foundation for the Dubai Visa Processing & Management Platform. We must choose a supported, actively maintained Java + Spring Boot release line, a reproducible build tool (without requiring global host installation), a repository layout that supports both the Spring Boot backend and Step 12's React frontend, and a maintainable Flyway migration structure for the 36-table V1 schema.

## Decision
1. **Runtime & Framework Versions:**
   - **Java 21 LTS** (installed locally: OpenJDK Temurin 21 LTS; first-class virtual threads & long-term support).
   - **Spring Boot 4.2.1** (latest actively maintained Spring Boot 4.x release on Spring Framework 7.1 and Hibernate 7; Spring Boot 3.5.x reached OSS EOL June 30, 2026, and 4.0.x reaches OSS EOL Dec 31, 2026).
   - Uses Spring Boot 4's modularized starters (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-flyway` + `flyway-mysql`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`).
2. **Build Tool:**
   - **Apache Maven with Maven Wrapper (`mvnw` / `mvnw.cmd`)** committed in `backend/`. Guarantees identical Maven builds across Windows, macOS, Linux, and CI without requiring a global Maven install.
3. **Repository & Package Layout:**
   - **Monorepo with `backend/`** (and future `frontend/` in Step 12), keeping `docs/` and `docker-compose.yml` at the repository root.
   - Base Java package: `com.visitdubai.visa`, organized by modular-monolith bounded contexts per [ADR-001](ADR-001-modular-monolith.md) and [04-domain-boundaries.md](../04-domain-boundaries.md):
     `common`, `identity`, `catalogue`, `application`, `document`, `partner`, `payment`, `notification`, `support`, `audit`.
4. **Core Platform Conventions:**
   - **UTC Everywhere:** JVM default timezone forced to `UTC` at startup + JDBC `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`, matching [ADR-002](ADR-002-primary-key-strategy.md).
   - **UUID Storage:** `hibernate.type.preferred_uuid_jdbc_type=BINARY` so Hibernate 7 maps `java.util.UUID` to `BINARY(16)` in standard RFC 4122 big-endian byte order.
   - **Schema Safety:** `spring.jpa.hibernate.ddl-auto=validate` across all profiles; all schema changes exclusively via Flyway (`V1`–`V7` domain-grouped baseline migrations for the 36 V1 tables + seed data).
   - **Error Contract & Observability:** Standardized RFC 9457 `ProblemDetail` JSON responses from a global `@RestControllerAdvice` handler, paired with an `X-Request-Id` correlation filter populated into SLF4J MDC.

## Consequences
- **Positive:** Active OSS security support, zero global build-tool friction, clean separation for future frontend, deterministic UTC/UUID behavior, and modular Flyway migrations verified against real MySQL 8 via Testcontainers.
- **Guardrail:** Never enable `ddl-auto: update` or `create` in any profile; never store secrets in `application*.yml` or `payment_gateways`.
