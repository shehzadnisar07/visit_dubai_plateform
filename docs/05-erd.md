# 05 — Database Design & Entity Relationship Diagram (V1 — Final Revised)

**Database Engine:** MySQL 8 (InnoDB, `utf8mb4_unicode_ci`)  
**Schema Evolution:** Versioned Flyway migrations only (`src/main/resources/db/migration/V*.sql`)  
**Standards:**
- **PK & UUID ([ADR-002](adr/ADR-002-primary-key-strategy.md)):** `BIGINT UNSIGNED AUTO_INCREMENT` internal PK + **`BINARY(16)` RFC 4122 UUID** (`UUID_TO_BIN(uuid, 0)` / Hibernate 6 native `UUID`) everywhere.
- **Timestamps ([ADR-002](adr/ADR-002-primary-key-strategy.md)):** **`DATETIME(6)` UTC** everywhere (no MySQL `TIMESTAMP` Year-2038 limit).
- **FK Actions ([ADR-003](adr/ADR-003-money-and-state-machines.md)):** **`ON DELETE RESTRICT`** on all domain/financial/audit FKs; `ON DELETE CASCADE` restricted strictly to pure join tables (`user_roles`, `role_permissions`).
- **Total V1 Tables:** **36 tables** across 9 modules (individually numbered 1–36 below).

**Related Docs:** [ADR-001](adr/ADR-001-modular-monolith.md), [ADR-002](adr/ADR-002-primary-key-strategy.md), [ADR-003](adr/ADR-003-money-and-state-machines.md), [04-domain-boundaries.md](04-domain-boundaries.md), [06-payment-and-refund-design.md](06-payment-and-refund-design.md)

---

## 1. Complete Entity Relationship Diagram (All 36 V1 Tables)

```mermaid
erDiagram
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : assigned_to
    roles ||--o{ role_permissions : grants
    permissions ||--o{ role_permissions : granted_by
    users ||--o{ refresh_tokens : owns
    users ||--o{ password_reset_tokens : requests

    visa_types ||--o{ visa_requirements : defines
    visa_types ||--o{ visa_pricing : priced_by

    users ||--o{ applications : submits
    visa_types ||--o{ applications : selected_for
    applications ||--|{ application_passengers : contains
    applications |o--o| application_passengers : primary_passenger
    visa_pricing ||--o{ application_passengers : quoted_from
    applications ||--o{ application_status_history : logs
    users ||--o{ application_status_history : changes
    applications ||--o{ staff_assignments : assigned_via
    users ||--o{ staff_assignments : assigned_to
    reference_sequences ||--o{ applications : allocates_ref

    application_passengers ||--o{ passenger_status_history : logs
    users ||--o{ passenger_status_history : changes
    applications ||--o{ application_documents : scopes_docs
    application_passengers ||--o{ application_documents : owns_docs
    users ||--o{ application_documents : uploads_or_verifies

    applications ||--o{ partner_submissions : scopes_submissions
    application_passengers ||--o{ partner_submissions : submitted_via
    partners ||--o{ partner_submissions : processes
    users ||--o{ partner_submissions : submits_to_partner
    partner_submissions ||--o{ partner_submission_events : logs_events
    users ||--o{ partner_submission_events : acts_on

    applications ||--o{ payments : has_obligations
    payments ||--o{ payment_attempts : attempted_via
    payments |o--o| payment_attempts : settled_by
    payment_gateways ||--o{ payment_attempts : executes
    payment_gateways ||--o{ payment_webhook_events : sends
    payments ||--o{ payment_webhook_events : receives
    payment_attempts ||--o{ payment_webhook_events : correlates
    payments ||--o{ payment_reconciliation_alerts : raises
    payment_attempts ||--o{ payment_reconciliation_alerts : flags
    payment_webhook_events ||--o{ payment_reconciliation_alerts : triggers
    users ||--o{ payment_reconciliation_alerts : resolves
    payments ||--o{ payment_disputes : disputed_via
    payment_attempts ||--o{ payment_disputes : charged_back_on
    payments ||--o{ refunds : obligation_scope
    payment_attempts ||--o{ refunds : reverses_attempt
    applications ||--o{ refunds : application_scope
    application_passengers ||--o{ refunds : optional_passenger_refund
    users ||--o{ refunds : initiates
    refunds ||--o{ refund_status_history : logs_refund_events
    users ||--o{ refund_status_history : updates_refund

    notification_templates ||--o{ notifications : renders
    users ||--o{ notifications : receives
    applications ||--o{ notifications : references
    outbox_events ||--o{ notifications : dispatches
    applications ||--o{ support_tickets : linked_to
    users ||--o{ support_tickets : opens_or_handles
    support_tickets ||--o{ support_ticket_messages : contains
    users ||--o{ support_ticket_messages : sends
    users ||--o{ activity_logs : performs
    users ||--o{ settings : updates
```
*(Note: `webhook_security_logs` is intentionally a standalone append-only security table with `gateway_code_claimed` and no FK to `payment_gateways`, so spoofed/unknown gateway codes can be logged without FK violations.)*

---

## 2. Normalized Table Catalogue (36 Tables)

### 2.1 Identity & RBAC Module (7 Tables)
1. **`users`**:
   - `id BIGINT UNSIGNED PK`, `public_id BINARY(16) UNIQUE`, `email VARCHAR(255) NOT NULL`, `password_hash VARCHAR(255) NOT NULL`
   - `full_name VARCHAR(150) NOT NULL`, `phone VARCHAR(30)`, `nationality_code CHAR(2)`
   - `user_type ENUM('CUSTOMER','STAFF') NOT NULL`, `status ENUM('ACTIVE','SUSPENDED','LOCKED') NOT NULL`
   - `email_verified_at DATETIME(6) NULL`, `mfa_enabled BOOLEAN DEFAULT FALSE`, `mfa_secret_encrypted VARCHAR(255) NULL`
   - `created_at DATETIME(6)`, `updated_at DATETIME(6)`, `deleted_at DATETIME(6) NULL`
   - **Soft-Delete Unique Guard (`ERD-020`):** `active_email VARCHAR(255) GENERATED ALWAYS AS (IF(deleted_at IS NULL, email, NULL)) STORED` + `UNIQUE KEY uq_users_active_email (active_email)`.
2. **`roles`**: `id BIGINT UNSIGNED PK`, `code VARCHAR(50) UNIQUE` (seeded: `CUSTOMER`, `SUPER_ADMIN`, `ADMIN`, `OPERATIONS_MANAGER`, `PROCESSING_STAFF`, `DOCUMENT_VERIFIER`, `FINANCE_MANAGER`, `CUSTOMER_SUPPORT`), `name VARCHAR(100)`, `is_system BOOLEAN`, `description VARCHAR(255)`.
3. **`permissions`**: `id BIGINT UNSIGNED PK`, `code VARCHAR(100) UNIQUE`, `module VARCHAR(50)`, `description VARCHAR(255)`.
4. **`user_roles`**: `user_id BIGINT UNSIGNED FK (ON DELETE CASCADE)`, `role_id BIGINT UNSIGNED FK (ON DELETE CASCADE)`, `PRIMARY KEY (user_id, role_id)`.
5. **`role_permissions`**: `role_id BIGINT UNSIGNED FK (ON DELETE CASCADE)`, `permission_id BIGINT UNSIGNED FK (ON DELETE CASCADE)`, `PRIMARY KEY (role_id, permission_id)`.
6. **`refresh_tokens`**: `id BIGINT UNSIGNED PK`, `user_id FK (ON DELETE RESTRICT)`, `family_id BINARY(16) NOT NULL`, `token_hash CHAR(64) UNIQUE`, `replaced_by_token_id FK NULL`, `expires_at DATETIME(6)`, `revoked_at DATETIME(6) NULL`, `revoked_reason VARCHAR(100) NULL`, `ip_address VARCHAR(45)`, `user_agent VARCHAR(255)`, `created_at DATETIME(6)`.
7. **`password_reset_tokens`**: `id BIGINT UNSIGNED PK`, `user_id FK (ON DELETE RESTRICT)`, `token_hash CHAR(64) UNIQUE`, `expires_at DATETIME(6)`, `used_at DATETIME(6) NULL`, `created_at DATETIME(6)`.

---

### 2.2 Visa Catalogue & Configurable Pricing Module (3 Tables)
8. **`visa_types`**:
   - `id BIGINT UNSIGNED PK`, `public_id BINARY(16) UNIQUE`, `code VARCHAR(50) NOT NULL`, `name`, `description`, `entry_type ENUM('SINGLE','MULTIPLE')`, `duration_days`, `validity_days`, `estimated_processing_days_min`, `estimated_processing_days_max`, `is_active`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`, `deleted_at DATETIME(6) NULL`
   - **Soft-Delete Unique Guard (`ERD-020`):** `active_code VARCHAR(50) GENERATED ALWAYS AS (IF(deleted_at IS NULL, code, NULL)) STORED` + `UNIQUE (active_code)`.
9. **`visa_requirements`** (`ERD-014`):
   - `id BIGINT UNSIGNED PK`, `visa_type_id FK (ON DELETE RESTRICT)`, `nationality_code CHAR(2) NULL` (`NULL` = global default), `document_type VARCHAR(50) NOT NULL`
   - `rule_action ENUM('REQUIRE','EXEMPT') NOT NULL DEFAULT 'REQUIRE'` *(explicitly supports nationality exemptions from global requirements)*
   - `label VARCHAR(150)`, `instructions TEXT`, `is_mandatory BOOLEAN DEFAULT TRUE`, `sort_order INT DEFAULT 0`
   - **Nullable-Safe Uniqueness:** `nationality_key CHAR(2) GENERATED ALWAYS AS (COALESCE(nationality_code, '**')) STORED` + `UNIQUE KEY uq_visa_req_nat_doc (visa_type_id, nationality_key, document_type)`.
10. **`visa_pricing`** (`ERD-013`):
    - `id BIGINT UNSIGNED PK`, `visa_type_id FK (ON DELETE RESTRICT)`, `nationality_code CHAR(2) NULL`, `processing_tier ENUM('STANDARD','EXPRESS')`, `age_group ENUM('ALL','ADULT','CHILD','INFANT')`, `currency_code CHAR(3)`
    - `government_fee DECIMAL(19,4)`, `partner_fee DECIMAL(19,4)`, `service_fee DECIMAL(19,4)`, `tax_amount DECIMAL(19,4)`, `refundable_service_fee_pct DECIMAL(5,2)`
    - `is_eligible BOOLEAN`, `is_active BOOLEAN`, `effective_from DATETIME(6) NOT NULL`, `effective_to DATETIME(6) NULL`
    - **Constraints:** `CHECK (effective_to IS NULL OR effective_to > effective_from)`, `CHECK (refundable_service_fee_pct >= 0 AND refundable_service_fee_pct <= 100)`, `nationality_key CHAR(2) GENERATED ALWAYS AS (COALESCE(nationality_code, '**')) STORED`, plus `open_ended_active_guard` unique key for active open-ended rows and service-layer overlap check under lock.

---

### 2.3 Application & Multi-Passenger Core Module (6 Tables)
11. **`applications`** (`ERD-006`, `ERD-007`, `ERD-008`, `ERD-016`):
    - `id BIGINT UNSIGNED PK`, `public_id BINARY(16) UNIQUE`, `reference_no VARCHAR(30) UNIQUE NULL` *(allocated from `reference_sequences` on submit)*
    - `customer_id FK -> users(id)`, `visa_type_id FK -> visa_types(id)`, `primary_passenger_id BIGINT UNSIGNED NULL` *(composite FK `(id, primary_passenger_id) -> application_passengers(application_id, id)`)*
    - `processing_tier ENUM('STANDARD','EXPRESS')`, `travel_date_from DATE NULL`, `travel_date_to DATE NULL`
    - **Strict Brief-Only V1 Status Enum:** `application_status ENUM('DRAFT','SUBMITTED','PAYMENT_PENDING','DOCUMENTS_UNDER_REVIEW','DOCUMENTS_REQUIRED','VERIFIED','PROCESSING','UNDER_REVIEW','APPROVED','REJECTED','COMPLETED','CANCELLED') NOT NULL DEFAULT 'DRAFT'`
    - **Multi-Obligation Aggregate Payment Status:** `payment_status ENUM('UNPAID','PARTIALLY_PAID','PENDING_VERIFICATION','PAID','FAILED','PARTIALLY_REFUNDED','REFUNDED','CANCELLED') NOT NULL DEFAULT 'UNPAID'`
    - **Exactly-One Primary Passenger Guard on Submit (`ERD-008`):** `CHECK (application_status = 'DRAFT' OR primary_passenger_id IS NOT NULL)`
    - **Locked Aggregate Pricing Snapshot:** `currency_code CHAR(3)`, `total_government_fee DECIMAL(19,4) NULL`, `total_partner_fee DECIMAL(19,4) NULL`, `total_service_fee DECIMAL(19,4) NULL`, `total_tax_amount DECIMAL(19,4) NULL`, `grand_total_amount DECIMAL(19,4) NULL`, `pricing_locked_at DATETIME(6) NULL`
    - **Retention & Audited Legal Hold (`ERD-006`):** `submitted_at DATETIME(6)`, `completed_at DATETIME(6)`, `cancelled_at DATETIME(6)`, `cancellation_reason VARCHAR(500)`, `retention_policy_days INT UNSIGNED DEFAULT 180`, `retention_purge_after DATETIME(6) NULL`, `legal_hold BOOLEAN DEFAULT FALSE`, `legal_hold_reason VARCHAR(255) NULL`, `legal_hold_set_by_user_id FK NULL`, `legal_hold_set_at DATETIME(6) NULL`, `legal_hold_released_by_user_id FK NULL`, `legal_hold_released_at DATETIME(6) NULL`
    - `version BIGINT DEFAULT 0`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`.
12. **`application_passengers`** (`ERD-008`, `ERD-010`, `ERD-016`):
    - `id BIGINT UNSIGNED PK`, `public_id BINARY(16) UNIQUE`, `application_id BIGINT UNSIGNED NOT NULL FK -> applications(id)`
    - `is_primary BOOLEAN DEFAULT FALSE` + `primary_passenger_guard` + `UNIQUE (primary_passenger_guard)`
    - `UNIQUE KEY uq_app_passenger (application_id, id)`
    - Personal & Passport: `first_name`, `last_name`, `date_of_birth`, `gender`, `nationality_code`, `passport_number`, `passport_issue_country`, `passport_issue_date`, `passport_expiry_date`, `email`, `phone`, `pii_anonymized_at DATETIME(6) NULL` (`ERD-006`)
    - Strict V1 Brief Status & Decision: `processing_status ENUM('DRAFT','SUBMITTED','PAYMENT_PENDING','DOCUMENTS_UNDER_REVIEW','DOCUMENTS_REQUIRED','VERIFIED','PROCESSING','UNDER_REVIEW','APPROVED','REJECTED','COMPLETED','CANCELLED') NOT NULL DEFAULT 'DRAFT'`, `decision_outcome ENUM('PENDING','APPROVED','REJECTED') DEFAULT 'PENDING'`, `decision_at DATETIME(6) NULL`, `decision_reason VARCHAR(500) NULL`
    - Per-Passenger Pricing Snapshot: `visa_pricing_id BIGINT UNSIGNED NULL FK -> visa_pricing(id)`, `currency_code CHAR(3)`, `government_fee`, `partner_fee`, `service_fee`, `tax_amount`, `total_amount`, `refundable_service_fee_pct` + `CHECK (total_amount = government_fee + partner_fee + service_fee + tax_amount)`
    - `version BIGINT DEFAULT 0`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`.
13. **`application_status_history`** *(Append-Only)*: `id`, `application_id FK`, `previous_status`, `new_status`, `changed_by_user_id FK NULL`, `internal_note`, `customer_visible_message`, `created_at DATETIME(6)`.
14. **`passenger_status_history`** *(Append-Only)*: `id`, `passenger_id FK`, `previous_status`, `new_status`, `changed_by_user_id FK NULL`, `internal_note`, `customer_visible_message`, `created_at DATETIME(6)`.
15. **`staff_assignments`** (`ERD-019`):
    - `id`, `application_id FK`, `staff_user_id FK`, `assigned_by_user_id FK`, `assignment_role ENUM('DOCUMENT_VERIFIER','PROCESSING_STAFF')`, `is_active BOOLEAN DEFAULT TRUE`, `assigned_at DATETIME(6)`, `unassigned_at DATETIME(6) NULL`, `unassigned_by_user_id FK NULL`, `unassignment_reason VARCHAR(500) NULL`
    - **Single Active Assignee per Role Guard:** `active_app_role_guard VARCHAR(64) GENERATED ALWAYS AS (IF(is_active, CONCAT(application_id, ':', assignment_role), NULL)) STORED` + `UNIQUE (active_app_role_guard)`.
16. **`reference_sequences`** (`ERD-018`):
    - `prefix VARCHAR(10) NOT NULL`, `seq_year SMALLINT UNSIGNED NOT NULL`, `current_value BIGINT UNSIGNED NOT NULL DEFAULT 0`, `PRIMARY KEY (prefix, seq_year)` *(atomic yearly `DVP-YYYY-NNNNNN` allocation via `LAST_INSERT_ID(current_value + 1)`)*.

---

### 2.4 Secure Document Management Module (1 Table)
17. **`application_documents`** (`ERD-011`):
    - `id BIGINT UNSIGNED PK`, `public_id BINARY(16) UNIQUE`, `application_id`, `passenger_id` + **Composite FK `(application_id, passenger_id) -> application_passengers(application_id, id)`**
    - `document_category ENUM('APPLICANT_PII','SUPPORTING','FINAL_VISA') NOT NULL`, `document_type VARCHAR(50) NOT NULL`, `version_number INT UNSIGNED NOT NULL DEFAULT 1`, `is_latest BOOLEAN NOT NULL DEFAULT TRUE`
    - **Versioning & Single-Latest Guards:** `UNIQUE (passenger_id, document_type, version_number)` + `latest_doc_guard VARCHAR(100) GENERATED ALWAYS AS (IF(is_latest, CONCAT(passenger_id, ':', document_type), NULL)) STORED` + `UNIQUE (latest_doc_guard)`
    - Storage & Validation: `original_filename`, `storage_bucket`, `quarantine_bucket VARCHAR(100) NULL`, `storage_object_key VARCHAR(512) UNIQUE`, `mime_type`, `file_size_bytes` (`CHECK <= 10485760`), `sha256_checksum CHAR(64)`
    - **Three Separated Lifecycles:**
      - `scan_status ENUM('PENDING','SCANNING','CLEAN','INFECTED','SCAN_FAILED') DEFAULT 'PENDING'`, `scanned_at DATETIME(6) NULL`, `scan_details VARCHAR(255) NULL`
      - `verification_status ENUM('AWAITING_SCAN','QUARANTINED','PENDING_REVIEW','VERIFIED','REJECTED','SUPERSEDED','NOT_REQUIRED') DEFAULT 'AWAITING_SCAN'` *(only enters `PENDING_REVIEW` once `scan_status = 'CLEAN'`; `FINAL_VISA` uses `NOT_REQUIRED`)*, `verified_by_user_id FK NULL`, `verified_at DATETIME(6) NULL`, `rejection_reason VARCHAR(500) NULL`
      - `purge_status ENUM('ACTIVE','PURGE_PENDING','PURGED','PURGE_FAILED') DEFAULT 'ACTIVE'`, `purge_after DATETIME(6) NULL` *(covers 180-day completed/cancelled PII, short-TTL `INFECTED` quarantine cleanup, and abandoned `DRAFT`/`SUPERSEDED` cleanup)*, `purge_attempts INT UNSIGNED DEFAULT 0`, `purge_last_error VARCHAR(500) NULL`, `purged_at DATETIME(6) NULL`
    - `uploaded_by_user_id FK`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`.

---

### 2.5 Partner & Sequential Submission Module (3 Tables)
18. **`partners`**:
    - `id`, `public_id BINARY(16) UNIQUE`, `code VARCHAR(50) NOT NULL`, `name`, `license_number`, `contact_email`, `portal_url`, `supported_methods`, `is_active`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`, `deleted_at DATETIME(6) NULL`
    - **Soft-Delete Unique Guard (`ERD-020`):** `active_code VARCHAR(50) GENERATED ALWAYS AS (IF(deleted_at IS NULL, code, NULL)) STORED` + `UNIQUE (active_code)`.
19. **`partner_submissions`** (`ERD-015`):
    - `id`, `public_id BINARY(16) UNIQUE`, `application_id`, `passenger_id`, `partner_id FK` + **Composite FK `(application_id, passenger_id) -> application_passengers(application_id, id)`**
    - `sequence_no INT UNSIGNED NOT NULL`, `submission_method ENUM('PORTAL','EMAIL')`, `external_reference VARCHAR(150) NULL`, `submission_status ENUM('SUBMITTED','UNDER_REVIEW','APPROVED','REJECTED','FAILED','REASSIGNED')`, `is_active BOOLEAN DEFAULT TRUE`
    - **Constraints:** `UNIQUE (passenger_id, sequence_no)`, `UNIQUE (partner_id, external_reference)`, `UNIQUE (active_passenger_guard)`, `CHECK (NOT (is_active = TRUE AND submission_status IN ('APPROVED','REJECTED','FAILED','REASSIGNED')))`
    - `submitted_by_user_id FK`, `submitted_at DATETIME(6)`, `notes TEXT NULL`, `version BIGINT DEFAULT 0`, `created_at DATETIME(6)`, `updated_at DATETIME(6)` *(reassignment history lives solely in `partner_submission_events`)*.
20. **`partner_submission_events`** *(Append-Only)*: `id`, `partner_submission_id FK`, `event_type ENUM('SUBMITTED','STATUS_UPDATED','DELAYED','FAILED','REASSIGNED','DECISION_RECEIVED')`, `previous_status`, `new_status`, `actor_user_id FK NULL`, `external_reference`, `notes`, `created_at DATETIME(6)`.

---

### 2.6 Payment Obligations, Attempts, Webhooks, Disputes & Refunds Module (9 Tables)
*(Exact SQL DDL & workflows in [06-payment-and-refund-design.md](06-payment-and-refund-design.md).)*
21. **`payment_gateways`** *(provider registry: `code`, `name`, `adapter_type`, `supported_currencies_json`, `is_active`, `is_sandbox`, `webhook_endpoint_path` — secrets live in vault/env, never DB)*
22. **`payments`** *(obligations + composite FK to `settled_attempt_id`)*
23. **`payment_attempts`** *(gateway attempts + dual-currency/exchange-rate source of truth + `settled_obligation_guard`)*
24. **`payment_webhook_events`** *(verified webhooks only, `gateway_id` FK, `duplicate_delivery_count`)*
25. **`webhook_security_logs`** *(append-only invalid-signature / spoofed webhook log)*
26. **`payment_reconciliation_alerts`** *(duplicate charges, mismatches, chargebacks, refund discrepancies)*
27. **`payment_disputes`** *(bank chargebacks, evidence deadlines, triggers `legal_hold`)*
28. **`refunds`** *(targets exact `payment_attempt_id`, `idempotency_key`, same-currency balance enforcement)*
29. **`refund_status_history`** *(append-only refund lifecycle)*

---

### 2.7 Notifications (Transactional Outbox), Support & Audit (7 Tables)
30. **`outbox_events`** (`ERD-012`, `ERD-021`):
    - `id BIGINT UNSIGNED PK`, `event_uuid BINARY(16) UNIQUE NOT NULL`, `aggregate_type VARCHAR(50)`, `aggregate_id BIGINT UNSIGNED NOT NULL`, `aggregate_version BIGINT NULL`, `event_type VARCHAR(100)`, `payload_json JSON` *(PII-scrubbed)*
    - `status ENUM('PENDING','PROCESSING','PUBLISHED','FAILED','DEAD_LETTER') DEFAULT 'PENDING'`
    - `retry_count INT UNSIGNED DEFAULT 0`, `max_retries INT UNSIGNED DEFAULT 5`, `next_attempt_at DATETIME(6)`, `locked_by VARCHAR(100) NULL`, `locked_at DATETIME(6) NULL`, `last_error TEXT NULL`, `created_at DATETIME(6)`, `published_at DATETIME(6) NULL`.
31. **`notification_templates`**: `id`, `code`, `channel`, `subject`, `body_template`, `is_active`, `UNIQUE (code, channel)`.
32. **`notifications`** (`ERD-012`):
    - `id`, `user_id FK`, `application_id FK NULL`, `template_id FK NULL`, `outbox_event_id FK NULL`, `channel`, `recipient_address`, `subject`, `body`, `status`, `retry_count`, `sent_at DATETIME(6) NULL`, `read_at DATETIME(6) NULL`, `error_message`, `created_at DATETIME(6)`
    - **Idempotency Guard:** `UNIQUE KEY uq_notif_outbox_user_channel (outbox_event_id, user_id, channel)`.
33. **`support_tickets`**: `id`, `public_id BINARY(16) UNIQUE`, `ticket_no UNIQUE`, `customer_id FK`, `application_id FK NULL`, `assigned_staff_id FK NULL`, `subject`, `status`, `priority`, `created_at DATETIME(6)`, `updated_at DATETIME(6)`.
34. **`support_ticket_messages`**: `id`, `ticket_id FK`, `sender_user_id FK`, `is_internal_note BOOLEAN`, `message`, `created_at DATETIME(6)`.
35. **`activity_logs`** *(Append-Only — `ERD-021`)*: `id BIGINT UNSIGNED PK`, `actor_user_id FK NULL`, `action VARCHAR(100)`, `entity_type VARCHAR(60)`, `entity_id BIGINT UNSIGNED NOT NULL`, `metadata_json JSON NULL`, `ip_address VARCHAR(45)`, `user_agent VARCHAR(255)`, `created_at DATETIME(6)`.
36. **`settings`**: `setting_key VARCHAR(100) PK`, `setting_value TEXT`, `value_type VARCHAR(30)`, `description VARCHAR(255)`, `updated_by_user_id FK NULL`, `updated_at DATETIME(6)`.

---

## 3. Core Indexing Strategy

| Table | Index | Purpose |
| --- | --- | --- |
| `applications` | `(customer_id, created_at DESC)` | Customer "My Applications" list |
| `applications` | `(application_status, payment_status, created_at DESC)` | Admin/Ops dashboard filters |
| `applications` | `(legal_hold, retention_purge_after)` | Daily 180-day PII purge job |
| `application_passengers` | `UNIQUE (application_id, id)` | Composite FK target enforcing app-passenger integrity |
| `application_passengers` | `UNIQUE (primary_passenger_guard)` | At most one primary passenger per application |
| `application_passengers` | `(passport_issue_country, passport_number)` | Country-scoped passport duplicate/history lookup |
| `application_documents` | `UNIQUE (passenger_id, document_type, version_number)` | Strict document versioning |
| `application_documents` | `UNIQUE (latest_doc_guard)` | Single `is_latest = TRUE` per passenger document type |
| `application_documents` | `(scan_status, created_at)` | ClamAV scan queue |
| `application_documents` | `(purge_status, purge_after)` | Retryable S3 purge worker (PII, quarantine, drafts) |
| `partner_submissions` | `UNIQUE (active_passenger_guard)` | DB-enforced sequential-only partner submissions |
| `partner_submissions` | `UNIQUE (passenger_id, sequence_no)` | Strict sequential partner numbering |
| `partner_submissions` | `UNIQUE (partner_id, external_reference)` | Prevents duplicate partner references |
| `payments` | `UNIQUE (settled_initial_app_guard)` | Single settled initial obligation per application |
| `payment_attempts` | `UNIQUE (settled_obligation_guard)` | Single `SUCCESS` attempt per payment obligation |
| `payment_attempts` | `(gateway_id, provider_session_ref)` | Fast checkout callback/session correlation |
| `payment_webhook_events` | `UNIQUE (gateway_id, provider_event_id)` | Idempotent verified webhook deduplication |
| `refunds` | `UNIQUE (idempotency_key)` | Idempotent refund requests (permits multiple partial refunds) |
| `refunds` | `(payment_attempt_id, status)` | Fast per-attempt `SUM` under `FOR UPDATE` lock |
| `outbox_events` | `(status, next_attempt_at, locked_at)` | `SKIP LOCKED` polling + stale-lease recovery |
| `outbox_events` | `(aggregate_type, aggregate_id, status)` | Per-aggregate ordering checks |
| `refresh_tokens` | `(family_id, revoked_at)` | Instant token-family revocation on reuse detection |
| `refresh_tokens` | `(user_id, revoked_at)` & `(expires_at)` | Logout-all-sessions & expired token cleanup |
| `activity_logs` | `(entity_type, entity_id, created_at DESC)` | Fast per-entity audit timeline |
| `activity_logs` | `(actor_user_id, created_at DESC)` | Fast per-staff audit review |
