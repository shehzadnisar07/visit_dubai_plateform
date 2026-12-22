# 06 — Payment Obligations, Attempts, Webhooks, Disputes & Refund Design (Step 2 — Final Revised)

**Purpose:** Production-grade database design, concurrency controls, and workflows for **Payment Obligations**, **Payment Attempts**, **Verified Webhooks**, **Disputes/Chargebacks**, and **Refunds**, resolving `ERD-001` through `ERD-005`, `ERD-007`, `ERD-009`, `ERD-021`–`ERD-024`.

**Standards:** Hybrid PK (`BIGINT UNSIGNED` PK + `BINARY(16)` RFC 4122 UUID per [ADR-002](adr/ADR-002-primary-key-strategy.md)), `DATETIME(6)` UTC everywhere, `DECIMAL(19,4)` money, explicit `ON DELETE RESTRICT` on all financial FKs.

---

## 1. Revised Payment Obligation, Attempt, Webhook & Dispute ERD

```mermaid
erDiagram
    applications ||--o{ payments : has_obligations
    payments ||--o{ payment_attempts : attempted_via
    payments |o--o| payment_attempts : settled_by
    payment_gateways ||--o{ payment_attempts : executes
    payment_gateways ||--o{ payment_webhook_events : sends
    payments ||--o{ payment_webhook_events : receives
    payment_attempts ||--o{ payment_webhook_events : correlates_to
    payments ||--o{ payment_reconciliation_alerts : raises
    payment_attempts ||--o{ payment_reconciliation_alerts : flags
    payment_webhook_events ||--o{ payment_reconciliation_alerts : triggers
    users ||--o{ payment_reconciliation_alerts : resolves
    payments ||--o{ payment_disputes : disputed_via
    payment_attempts ||--o{ payment_disputes : charged_back_on
```

---

## 2. Revised Refund & Refund History ERD

```mermaid
erDiagram
    payments ||--o{ refunds : obligation_scope
    payment_attempts ||--o{ refunds : reverses_attempt
    applications ||--o{ refunds : application_scope
    application_passengers ||--o{ refunds : optional_passenger_scope
    users ||--o{ refunds : initiated_by
    refunds ||--o{ refund_status_history : logs_events
    users ||--o{ refund_status_history : acts_on
```

---

## 3. MySQL 8 Column Definitions, Constraints & Indexes

### 3.0 `payment_gateways` (Provider Registry — Non-Secret Configuration)
```sql
CREATE TABLE payment_gateways (
    id                        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                 BINARY(16)      NOT NULL,
    code                      VARCHAR(50)     NOT NULL, -- e.g. 'STRIPE', 'TAP', 'PAYTABS', 'NETWORK_INTL'
    name                      VARCHAR(100)    NOT NULL,
    adapter_type              VARCHAR(50)     NOT NULL, -- Strategy bean discriminator
    supported_currencies_json JSON            NOT NULL, -- e.g. ["AED","USD","EUR"]
    is_active                 BOOLEAN         NOT NULL DEFAULT FALSE,
    is_sandbox                BOOLEAN         NOT NULL DEFAULT TRUE,
    webhook_endpoint_path     VARCHAR(150)    NOT NULL, -- e.g. '/api/v1/webhooks/payments/stripe'
    display_order             INT UNSIGNED    NOT NULL DEFAULT 0,
    created_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                              ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_payment_gateways_public_id (public_id),
    UNIQUE KEY uq_payment_gateways_code (code),
    KEY idx_payment_gateways_active (is_active, display_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```
*(Security invariant: API keys, webhook signing secrets, and merchant credentials are **never** stored in `payment_gateways`; they are injected via environment variables / secret manager keyed by `code`.)*

### 3.1 `payments` (Payment Obligation Ledger)
```sql
CREATE TABLE payments (
    id                        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                 BINARY(16)      NOT NULL,
    application_id            BIGINT UNSIGNED NOT NULL,
    obligation_type           ENUM('INITIAL_APPLICATION','INSTALMENT','ADDITIONAL_FEE')
                                              NOT NULL DEFAULT 'INITIAL_APPLICATION',
    sequence_no               INT UNSIGNED    NOT NULL DEFAULT 1,

    -- Obligation expected amount in application base currency
    base_currency_code        CHAR(3)         NOT NULL,
    base_amount               DECIMAL(19,4)   NOT NULL,

    status                    ENUM('UNPAID','PENDING_VERIFICATION','PAID','FAILED',
                                   'PARTIALLY_REFUNDED','REFUNDED','CANCELLED')
                                              NOT NULL DEFAULT 'UNPAID',
    settled_attempt_id        BIGINT UNSIGNED NULL,
    paid_at                   DATETIME(6)     NULL,
    reconciliation_notes      TEXT            NULL,
    version                   BIGINT          NOT NULL DEFAULT 0,
    created_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                              ON UPDATE CURRENT_TIMESTAMP(6),

    -- Conditional guard: enforces at most 1 settled INITIAL_APPLICATION obligation per application
    -- while allowing separate INSTALMENT / ADDITIONAL_FEE obligations if needed.
    settled_initial_app_guard BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(obligation_type = 'INITIAL_APPLICATION'
           AND status IN ('PAID','PARTIALLY_REFUNDED','REFUNDED'),
           application_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_payments_public_id (public_id),
    UNIQUE KEY uq_payments_app_type_seq (application_id, obligation_type, sequence_no),
    UNIQUE KEY uq_one_settled_initial_payment_per_app (settled_initial_app_guard),
    KEY idx_payments_app_status (application_id, status),
    CONSTRAINT fk_payments_application FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    -- Composite FK added via ALTER TABLE after payment_attempts creation:
    -- FOREIGN KEY (id, settled_attempt_id) REFERENCES payment_attempts (payment_id, id) ON DELETE RESTRICT
    CONSTRAINT chk_payments_base_amount_pos CHECK (base_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```
*(Note: `payment_attempts` is the single source of truth for gateway-charged currency, charged amount, and exchange rate—eliminating duplicate drift on `payments` per `ERD-009`.)*

### 3.2 `payment_attempts` (Gateway Execution History — Never Overwrite Failures)
```sql
CREATE TABLE payment_attempts (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                BINARY(16)      NOT NULL,
    payment_id               BIGINT UNSIGNED NOT NULL,
    gateway_id               BIGINT UNSIGNED NOT NULL,
    attempt_no               INT UNSIGNED    NOT NULL,
    idempotency_key          VARCHAR(128)    NOT NULL,
    provider_session_ref     VARCHAR(255)    NULL,
    provider_transaction_ref VARCHAR(255)    NULL,

    -- Source of truth for gateway settlement currency & exchange rate
    base_currency_code       CHAR(3)         NOT NULL,
    base_amount              DECIMAL(19,4)   NOT NULL,
    charged_currency_code    CHAR(3)         NOT NULL,
    charged_amount           DECIMAL(19,4)   NOT NULL,
    exchange_rate            DECIMAL(18,8)   NOT NULL DEFAULT 1.00000000,
    exchange_rate_source     VARCHAR(50)     NOT NULL DEFAULT 'FIXED_SAME_CURRENCY',
    exchange_rate_at         DATETIME(6)     NOT NULL,

    status                   ENUM('INITIATED','PENDING','PROCESSING','SUCCESS',
                                  'FAILED','TIMEOUT_UNVERIFIED','CANCELLED',
                                  'DUPLICATE_SETTLEMENT_CONFLICT')
                                             NOT NULL DEFAULT 'INITIATED',
    failure_code             VARCHAR(100)    NULL,
    failure_reason           VARCHAR(500)    NULL,
    provider_response_json   JSON            NULL,   -- Scrubbed of PCI/unnecessary PII before persist
    initiated_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at             DATETIME(6)     NULL,
    version                  BIGINT          NOT NULL DEFAULT 0,

    -- Enforces at most ONE SUCCESS attempt settling a given payment obligation
    settled_obligation_guard BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(status = 'SUCCESS', payment_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_attempt_public_id (public_id),
    UNIQUE KEY uq_attempt_payment_id_pair (payment_id, id), -- Target for payments composite FK
    UNIQUE KEY uq_attempt_idempotency (idempotency_key),
    UNIQUE KEY uq_attempt_payment_no (payment_id, attempt_no),
    UNIQUE KEY uq_attempt_gateway_tx_ref (gateway_id, provider_transaction_ref),
    UNIQUE KEY uq_one_success_attempt_per_obligation (settled_obligation_guard),
    KEY idx_attempt_payment_status (payment_id, status),
    KEY idx_attempt_gateway_session (gateway_id, provider_session_ref),
    CONSTRAINT fk_attempt_payment FOREIGN KEY (payment_id)
        REFERENCES payments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_attempt_gateway FOREIGN KEY (gateway_id)
        REFERENCES payment_gateways (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_attempt_amounts_pos CHECK (base_amount > 0 AND charged_amount > 0 AND exchange_rate > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

### 3.3 `payment_webhook_events` (Verified Only) & `webhook_security_logs` (Invalid/Unauthenticated)
```sql
CREATE TABLE payment_webhook_events (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    gateway_id               BIGINT UNSIGNED NOT NULL,
    provider_event_id        VARCHAR(255)    NOT NULL,
    provider_transaction_ref VARCHAR(255)    NULL,
    payment_id               BIGINT UNSIGNED NULL,
    payment_attempt_id       BIGINT UNSIGNED NULL,
    event_type               VARCHAR(100)    NOT NULL,
    signature_header         VARCHAR(512)    NOT NULL,
    payload_sha256           CHAR(64)        NOT NULL,
    payload_json             JSON            NOT NULL, -- Scrubbed of PCI/unnecessary PII
    processing_status        ENUM('RECEIVED','PROCESSED','CONFLICT_LOGGED','FAILED')
                                             NOT NULL DEFAULT 'RECEIVED',
    attempt_count            INT UNSIGNED    NOT NULL DEFAULT 1,
    duplicate_delivery_count INT UNSIGNED    NOT NULL DEFAULT 0,
    last_error               TEXT            NULL,
    received_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    processed_at             DATETIME(6)     NULL,

    PRIMARY KEY (id),
    UNIQUE KEY uq_webhook_gateway_event (gateway_id, provider_event_id),
    KEY idx_webhook_tx_ref (gateway_id, provider_transaction_ref),
    KEY idx_webhook_status (processing_status, received_at),
    CONSTRAINT fk_webhook_gateway FOREIGN KEY (gateway_id)
        REFERENCES payment_gateways (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_webhook_payment FOREIGN KEY (payment_id)
        REFERENCES payments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_webhook_attempt FOREIGN KEY (payment_attempt_id)
        REFERENCES payment_attempts (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Isolates invalid-signature / spoofed traffic so attackers cannot collide with
-- UNIQUE (gateway_id, provider_event_id) in payment_webhook_events.
CREATE TABLE webhook_security_logs (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    gateway_code_claimed     VARCHAR(50)     NOT NULL,
    source_ip                VARCHAR(45)     NULL,
    failure_reason           VARCHAR(255)    NOT NULL,
    payload_sha256           CHAR(64)        NOT NULL,
    headers_redacted_json    JSON            NULL,
    received_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_wh_sec_received (received_at),
    KEY idx_wh_sec_ip (source_ip, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

### 3.4 `payment_disputes` (Chargebacks) & `payment_reconciliation_alerts`
```sql
CREATE TABLE payment_disputes (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                BINARY(16)      NOT NULL,
    payment_id               BIGINT UNSIGNED NOT NULL,
    payment_attempt_id       BIGINT UNSIGNED NOT NULL,
    provider_dispute_ref     VARCHAR(255)    NOT NULL,
    disputed_currency_code   CHAR(3)         NOT NULL,
    disputed_amount          DECIMAL(19,4)   NOT NULL,
    dispute_fee_amount       DECIMAL(19,4)   NOT NULL DEFAULT 0.0000,
    reason_code              VARCHAR(100)    NULL,
    status                   ENUM('OPEN','EVIDENCE_SUBMITTED','UNDER_REVIEW','WON','LOST','CLOSED')
                                             NOT NULL DEFAULT 'OPEN',
    evidence_due_at          DATETIME(6)     NULL,
    opened_at                DATETIME(6)     NOT NULL,
    resolved_at              DATETIME(6)     NULL,
    notes                    TEXT            NULL,
    version                  BIGINT          NOT NULL DEFAULT 0,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                             ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_dispute_public_id (public_id),
    UNIQUE KEY uq_dispute_provider_ref (provider_dispute_ref),
    KEY idx_dispute_attempt_status (payment_attempt_id, status),
    KEY idx_dispute_payment_status (payment_id, status),
    CONSTRAINT fk_dispute_payment FOREIGN KEY (payment_id)
        REFERENCES payments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_dispute_attempt FOREIGN KEY (payment_id, payment_attempt_id)
        REFERENCES payment_attempts (payment_id, id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_dispute_amount_pos CHECK (disputed_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_reconciliation_alerts (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                BINARY(16)      NOT NULL,
    payment_id               BIGINT UNSIGNED NOT NULL,
    payment_attempt_id       BIGINT UNSIGNED NULL,
    webhook_event_id         BIGINT UNSIGNED NULL,
    alert_type               ENUM('DUPLICATE_SUCCESSFUL_CHARGE','AMOUNT_MISMATCH',
                                  'CURRENCY_MISMATCH','ORPHAN_GATEWAY_SUCCESS',
                                  'REFUND_DISCREPANCY','CHARGEBACK_OPENED')
                                             NOT NULL,
    severity                 ENUM('HIGH','CRITICAL') NOT NULL DEFAULT 'CRITICAL',
    status                   ENUM('OPEN','INVESTIGATING','RESOLVED_REFUNDED','RESOLVED_DISMISSED')
                                             NOT NULL DEFAULT 'OPEN',
    details_json             JSON            NOT NULL,
    resolved_by_user_id      BIGINT UNSIGNED NULL,
    resolution_notes         TEXT            NULL,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at              DATETIME(6)     NULL,

    PRIMARY KEY (id),
    UNIQUE KEY uq_recon_alert_public_id (public_id),
    KEY idx_recon_status_created (status, created_at),
    CONSTRAINT fk_recon_payment FOREIGN KEY (payment_id)
        REFERENCES payments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_recon_attempt FOREIGN KEY (payment_attempt_id)
        REFERENCES payment_attempts (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_recon_webhook FOREIGN KEY (webhook_event_id)
        REFERENCES payment_webhook_events (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_recon_resolver FOREIGN KEY (resolved_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

### 3.5 `refunds` & `refund_status_history`
```sql
CREATE TABLE refunds (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                BINARY(16)      NOT NULL,
    payment_id               BIGINT UNSIGNED NOT NULL,
    payment_attempt_id       BIGINT UNSIGNED NOT NULL, -- Targets exact gateway transaction (settled OR duplicate)
    application_id           BIGINT UNSIGNED NOT NULL,
    passenger_id             BIGINT UNSIGNED NULL,     -- NULL = application-level or duplicate-charge refund
    idempotency_key          VARCHAR(128)    NOT NULL,

    -- Backend-computed calculation snapshot (immutable financial history)
    refund_type              ENUM('PARTIAL_SERVICE_FEE','FULL','DUPLICATE_CHARGE','MANUAL_ADJUSTMENT')
                                             NOT NULL,
    base_currency_code       CHAR(3)         NOT NULL,
    refundable_base_amount   DECIMAL(19,4)   NOT NULL,
    applied_refund_pct       DECIMAL(5,2)    NOT NULL,
    -- Must match target payment_attempts.charged_currency_code for apples-to-apples balance math
    refund_currency_code     CHAR(3)         NOT NULL,
    refund_amount            DECIMAL(19,4)   NOT NULL,
    exchange_rate            DECIMAL(18,8)   NOT NULL DEFAULT 1.00000000,
    exchange_rate_source     VARCHAR(50)     NOT NULL DEFAULT 'ORIGINAL_PAYMENT_RATE',
    exchange_rate_at         DATETIME(6)     NOT NULL,

    provider_refund_ref      VARCHAR(255)    NULL,
    status                   ENUM('PENDING','PROCESSING','SUCCESS','FAILED','RECONCILIATION_REQUIRED')
                                             NOT NULL DEFAULT 'PENDING',
    reason                   VARCHAR(500)    NOT NULL,
    initiated_by_user_id     BIGINT UNSIGNED NOT NULL,
    failure_reason           VARCHAR(500)    NULL,
    retry_count              INT UNSIGNED    NOT NULL DEFAULT 0,
    version                  BIGINT          NOT NULL DEFAULT 0,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    processed_at             DATETIME(6)     NULL,
    updated_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                             ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_refund_public_id (public_id),
    UNIQUE KEY uq_refund_idempotency_key (idempotency_key),
    KEY idx_refund_attempt_status (payment_attempt_id, status),
    KEY idx_refund_payment_status (payment_id, status),
    KEY idx_refund_passenger_status (application_id, passenger_id, status),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id)
        REFERENCES payments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_attempt FOREIGN KEY (payment_id, payment_attempt_id)
        REFERENCES payment_attempts (payment_id, id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_application FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_app_passenger FOREIGN KEY (application_id, passenger_id)
        REFERENCES application_passengers (application_id, id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_initiator FOREIGN KEY (initiated_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_refund_amount_pos CHECK (refund_amount > 0 AND refundable_base_amount > 0),
    CONSTRAINT chk_refund_pct_range CHECK (applied_refund_pct >= 0 AND applied_refund_pct <= 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE refund_status_history (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    refund_id                BIGINT UNSIGNED NOT NULL,
    previous_status          VARCHAR(30)     NULL,
    new_status               VARCHAR(30)     NOT NULL,
    actor_user_id            BIGINT UNSIGNED NULL,
    provider_refund_ref      VARCHAR(255)    NULL,
    notes                    TEXT            NULL,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_refund_hist_refund (refund_id, created_at),
    CONSTRAINT fk_refund_hist_refund FOREIGN KEY (refund_id)
        REFERENCES refunds (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_hist_actor FOREIGN KEY (actor_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

---

## 4. Transaction Boundaries, Concurrency & Aggregation Rules

### Consistent Lock Ordering (Deadlock Prevention)
1. Lock parent `applications` row (when recalculating `applications.payment_status` or setting `legal_hold`), then lock `payments` (`SELECT * FROM payments WHERE id = ? FOR UPDATE`).
2. Read/validate child `payment_attempts`, `payment_disputes`, and `refunds`.
3. Mutate state + insert append-only history + insert `outbox_events` (`event_uuid` set).
4. **Commit and release all DB locks before any external gateway HTTP call.**

### Per-Attempt Concurrent Refund Balance Check (`ERD-002`, `ERD-003`, `ERD-004`)
Inside Transaction A (after `SELECT * FROM payments WHERE id = ? FOR UPDATE`):
1. Check `refunds.idempotency_key`: if found, return existing refund immediately.
2. Identify target `payment_attempt_id`:
   - For `DUPLICATE_CHARGE` refunds: targets the `DUPLICATE_SETTLEMENT_CONFLICT` attempt (does **not** touch `payments.settled_attempt_id` or alter `payments.status = 'PAID'`).
   - For normal refunds (`PARTIAL_SERVICE_FEE`, `FULL`, `MANUAL_ADJUSTMENT`): targets `payments.settled_attempt_id`.
3. Enforce `refund_currency_code == target_attempt.charged_currency_code`.
4. Sum existing reserved/completed refunds **for that specific `payment_attempt_id`** (`status IN ('PENDING','PROCESSING','SUCCESS')`) **plus** active/lost `payment_disputes` (`status IN ('OPEN','EVIDENCE_SUBMITTED','UNDER_REVIEW','LOST')`) on that attempt:
   - Verify `reserved_refunds + disputed_total + new_refund_amount <= target_attempt.charged_amount`.
   - For passenger-level refunds: also verify passenger-scoped reserved total does not exceed the passenger's snapshotted refundable cap.
5. Insert `refunds` (`PENDING`), `refund_status_history`, and `outbox_events` (`REFUND_DISPATCH`), then **COMMIT**.
6. Async outbox worker calls the gateway refund API outside any DB lock; outcome/webhook updates `refunds`, `refund_status_history`, `payments.status`, and `applications.payment_status`.

### Multi-Obligation `applications.payment_status` Aggregation (`ERD-007`)
Computed across all non-cancelled `payments` rows for the application:
- All `UNPAID` / `FAILED` → `UNPAID` (or `FAILED` if latest attempt failed and none paid).
- Some obligations `PAID` and others still `UNPAID`/`PENDING_VERIFICATION` → `PARTIALLY_PAID`.
- All active obligations `PAID` → `PAID`.
- Any settled obligation `PARTIALLY_REFUNDED` (or subset `REFUNDED`) → `PARTIALLY_REFUNDED`.
- All settled obligations `REFUNDED` → `REFUNDED`.
- Partner submission guard checks that the `INITIAL_APPLICATION` obligation (and any mandatory active fee obligations) are `PAID` and have no blocking open chargeback.

---

## 5. Webhook Security, Disputes & JSON Scrubbing (`ERD-005`, `ERD-024`)
1. **Verify Signature Before DB Insert:** Invalid signatures never touch `payment_webhook_events`—they are logged to `webhook_security_logs` and rejected (`401/400`), preventing `provider_event_id` collision attacks.
2. **Idempotency:** On verified `(gateway_id, provider_event_id)`: if existing row is `PROCESSED` or `CONFLICT_LOGGED`, increment `duplicate_delivery_count` and return `200 OK`; if `FAILED`, increment `attempt_count` and retry.
3. **Chargeback Webhooks:** Insert/update `payment_disputes`, automatically set `applications.legal_hold = TRUE` (with system actor & timestamp), and raise a `CRITICAL` `CHARGEBACK_OPENED` alert in `payment_reconciliation_alerts`.
4. **PII/PCI Scrubbing:** Gateway adapters strip card PAN/CVV/tokens and non-essential personal fields before writing `provider_response_json` or `payload_json`.

---

## 6. Business Rules Still Requiring Client Confirmation
1. Single vs. multiple payment obligations per application in V1 (schema supports both).
2. Automatic vs. conditional refund eligibility on UAE rejection (e.g., fraud/overstay exclusions).
3. Exact default `refundable_service_fee_pct`.
4. Multi-currency refund exchange-rate rule (original payment rate vs. refund-date rate).
5. Legal country of registration & approved payment merchant accounts (before Step 8).
