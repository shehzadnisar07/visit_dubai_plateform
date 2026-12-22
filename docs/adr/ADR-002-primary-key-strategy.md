# ADR-002: Hybrid Primary Key, UUID Byte Order & UTC Timestamp Standards

- **Status:** Accepted (Updated — Incorporates `ERD-001`, `ERD-021`, `ERD-022`)
- **Date:** 2026-12-17
- **Deciders:** Engineering Lead & Product Owner

## Context
MySQL InnoDB clusters table rows physically by the Primary Key and copies the PK into every secondary index. Simultaneously, REST APIs must never expose sequential internal database IDs, ORM and SQL scripts must agree on binary UUID byte order, and date-time columns must avoid MySQL's `TIMESTAMP` Year-2038 overflow while providing sub-second event ordering.

## Decision
1. **Hybrid Primary Key Strategy:**
   - Every table uses `id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY` for internal joins and foreign keys (except pure key-value/composite-PK tables like `user_roles`, `role_permissions`, `settings`, `reference_sequences`).
   - Externally addressable entities expose `public_id BINARY(16) NOT NULL UNIQUE` (serialized as standard UUID strings in JSON), and `applications` additionally exposes `reference_no` (`DVP-2026-000123`).
2. **Standardized RFC 4122 UUID Byte Order (`ERD-001`):**
   - Every UUID column (`public_id`, `refresh_tokens.family_id`, `outbox_events.event_uuid`) uses **`BINARY(16) NOT NULL`** stored in **standard RFC 4122 byte order**—matching Hibernate 6's native `java.util.UUID` ↔ `BINARY(16)` mapping and MySQL 8's **`UUID_TO_BIN(uuid, 0)` / `BIN_TO_UUID(col, 0)`**.
   - *Forbidden:* Do **not** use `UUID_TO_BIN(uuid, 1)` (byte-swapped) anywhere in Flyway migrations or SQL queries, as it conflicts with Hibernate 6's native RFC 4122 byte order.
3. **Internal Polymorphic Reference Columns (`ERD-021`):**
   - `outbox_events.aggregate_id` and `activity_logs.entity_id` use **`BIGINT UNSIGNED NOT NULL`** (storing the internal PK) rather than untyped `VARCHAR(64)` strings.
4. **UTC `DATETIME(6)` Standard (`ERD-022`):**
   - All date-time columns across the schema use **`DATETIME(6)`** stored in **UTC** (enforced via JDBC `connectionTimeZone=UTC` and JVM `UTC` timezone), avoiding MySQL `TIMESTAMP`'s `2038-01-19` limit and guaranteeing microsecond precision for rapid audit/status/webhook ordering.

## Consequences
- **Positive:** Fast sequential InnoDB clustered inserts, compact 8-byte FKs, 16-byte UUID indexes with zero ORM/SQL byte-order mismatch, no Year-2038 bug, and deterministic sub-second event ordering.
- **Guardrail:** Never serialize internal `id` values in public API DTOs; always use `UUID_TO_BIN(?, 0)` in raw SQL and `DATETIME(6)` UTC for all timestamps.
