-- ============================================================================
-- V5: Payment Obligations, Attempts, Webhooks, Disputes & Refunds (9 Tables)
-- Reference: docs/06-payment-and-refund-design.md
-- ============================================================================

CREATE TABLE payment_gateways (
    id                        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                 BINARY(16)      NOT NULL,
    code                      VARCHAR(50)     NOT NULL,
    name                      VARCHAR(100)    NOT NULL,
    adapter_type              VARCHAR(50)     NOT NULL,
    supported_currencies_json JSON            NOT NULL,
    is_active                 BOOLEAN         NOT NULL DEFAULT FALSE,
    is_sandbox                BOOLEAN         NOT NULL DEFAULT TRUE,
    webhook_endpoint_path     VARCHAR(150)    NOT NULL,
    display_order             INT UNSIGNED    NOT NULL DEFAULT 0,
    created_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                              ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_payment_gateways_public_id (public_id),
    UNIQUE KEY uq_payment_gateways_code (code),
    KEY idx_payment_gateways_active (is_active, display_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payments (
    id                        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                 BINARY(16)      NOT NULL,
    application_id            BIGINT UNSIGNED NOT NULL,
    obligation_type           ENUM('INITIAL_APPLICATION', 'INSTALMENT', 'ADDITIONAL_FEE')
                                              NOT NULL DEFAULT 'INITIAL_APPLICATION',
    sequence_no               INT UNSIGNED    NOT NULL DEFAULT 1,

    base_currency_code        CHAR(3)         NOT NULL,
    base_amount               DECIMAL(19, 4)  NOT NULL,

    status                    ENUM(
        'UNPAID', 'PENDING_VERIFICATION', 'PAID', 'FAILED',
        'PARTIALLY_REFUNDED', 'REFUNDED', 'CANCELLED'
    ) NOT NULL DEFAULT 'UNPAID',
    settled_attempt_id        BIGINT UNSIGNED NULL,
    paid_at                   DATETIME(6)     NULL,
    reconciliation_notes      TEXT            NULL,
    version                   BIGINT          NOT NULL DEFAULT 0,
    created_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                              ON UPDATE CURRENT_TIMESTAMP(6),

    settled_initial_app_guard BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(obligation_type = 'INITIAL_APPLICATION'
           AND status IN ('PAID', 'PARTIALLY_REFUNDED', 'REFUNDED'),
           application_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_payments_public_id (public_id),
    UNIQUE KEY uq_payments_app_type_seq (application_id, obligation_type, sequence_no),
    UNIQUE KEY uq_one_settled_initial_payment_per_app (settled_initial_app_guard),
    KEY idx_payments_app_status (application_id, status),
    CONSTRAINT fk_payments_application FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_payments_base_amount_pos CHECK (base_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_attempts (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                BINARY(16)      NOT NULL,
    payment_id               BIGINT UNSIGNED NOT NULL,
    gateway_id               BIGINT UNSIGNED NOT NULL,
    attempt_no               INT UNSIGNED    NOT NULL,
    idempotency_key          VARCHAR(128)    NOT NULL,
    provider_session_ref     VARCHAR(255)    NULL,
    provider_transaction_ref VARCHAR(255)    NULL,

    base_currency_code       CHAR(3)         NOT NULL,
    base_amount              DECIMAL(19, 4)  NOT NULL,
    charged_currency_code    CHAR(3)         NOT NULL,
    charged_amount           DECIMAL(19, 4)  NOT NULL,
    exchange_rate            DECIMAL(18, 8)  NOT NULL DEFAULT 1.00000000,
    exchange_rate_source     VARCHAR(50)     NOT NULL DEFAULT 'FIXED_SAME_CURRENCY',
    exchange_rate_at         DATETIME(6)     NOT NULL,

    status                   ENUM(
        'INITIATED', 'PENDING', 'PROCESSING', 'SUCCESS',
        'FAILED', 'TIMEOUT_UNVERIFIED', 'CANCELLED',
        'DUPLICATE_SETTLEMENT_CONFLICT'
    ) NOT NULL DEFAULT 'INITIATED',
    failure_code             VARCHAR(100)    NULL,
    failure_reason           VARCHAR(500)    NULL,
    provider_response_json   JSON            NULL,
    initiated_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at             DATETIME(6)     NULL,
    version                  BIGINT          NOT NULL DEFAULT 0,

    settled_obligation_guard BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(status = 'SUCCESS', payment_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_attempt_public_id (public_id),
    UNIQUE KEY uq_attempt_payment_id_pair (payment_id, id),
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
    CONSTRAINT chk_attempt_amounts_pos CHECK (
        base_amount > 0 AND charged_amount > 0 AND exchange_rate > 0
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE payments
    ADD CONSTRAINT fk_payments_settled_attempt
        FOREIGN KEY (id, settled_attempt_id)
        REFERENCES payment_attempts (payment_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT;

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
    payload_json             JSON            NOT NULL,
    processing_status        ENUM('RECEIVED', 'PROCESSED', 'CONFLICT_LOGGED', 'FAILED')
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

CREATE TABLE webhook_security_logs (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    gateway_code_claimed  VARCHAR(50)     NOT NULL,
    source_ip             VARCHAR(45)     NULL,
    failure_reason        VARCHAR(255)    NOT NULL,
    payload_sha256        CHAR(64)        NOT NULL,
    headers_redacted_json JSON            NULL,
    received_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_wh_sec_received (received_at),
    KEY idx_wh_sec_ip (source_ip, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_disputes (
    id                     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id              BINARY(16)      NOT NULL,
    payment_id             BIGINT UNSIGNED NOT NULL,
    payment_attempt_id     BIGINT UNSIGNED NOT NULL,
    provider_dispute_ref   VARCHAR(255)    NOT NULL,
    disputed_currency_code CHAR(3)         NOT NULL,
    disputed_amount        DECIMAL(19, 4)  NOT NULL,
    dispute_fee_amount     DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    reason_code            VARCHAR(100)    NULL,
    status                 ENUM('OPEN', 'EVIDENCE_SUBMITTED', 'UNDER_REVIEW', 'WON', 'LOST', 'CLOSED')
                                           NOT NULL DEFAULT 'OPEN',
    evidence_due_at        DATETIME(6)     NULL,
    opened_at              DATETIME(6)     NOT NULL,
    resolved_at            DATETIME(6)     NULL,
    notes                  TEXT            NULL,
    version                BIGINT          NOT NULL DEFAULT 0,
    created_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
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
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id           BINARY(16)      NOT NULL,
    payment_id          BIGINT UNSIGNED NOT NULL,
    payment_attempt_id  BIGINT UNSIGNED NULL,
    webhook_event_id    BIGINT UNSIGNED NULL,
    alert_type          ENUM(
        'DUPLICATE_SUCCESSFUL_CHARGE', 'AMOUNT_MISMATCH', 'CURRENCY_MISMATCH',
        'ORPHAN_GATEWAY_SUCCESS', 'REFUND_DISCREPANCY', 'CHARGEBACK_OPENED'
    ) NOT NULL,
    severity            ENUM('HIGH', 'CRITICAL') NOT NULL DEFAULT 'CRITICAL',
    status              ENUM('OPEN', 'INVESTIGATING', 'RESOLVED_REFUNDED', 'RESOLVED_DISMISSED')
                                        NOT NULL DEFAULT 'OPEN',
    details_json        JSON            NOT NULL,
    resolved_by_user_id BIGINT UNSIGNED NULL,
    resolution_notes    TEXT            NULL,
    created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at         DATETIME(6)     NULL,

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

CREATE TABLE refunds (
    id                     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id              BINARY(16)      NOT NULL,
    payment_id             BIGINT UNSIGNED NOT NULL,
    payment_attempt_id     BIGINT UNSIGNED NOT NULL,
    application_id         BIGINT UNSIGNED NOT NULL,
    passenger_id           BIGINT UNSIGNED NULL,
    idempotency_key        VARCHAR(128)    NOT NULL,

    refund_type            ENUM('PARTIAL_SERVICE_FEE', 'FULL', 'DUPLICATE_CHARGE', 'MANUAL_ADJUSTMENT')
                                           NOT NULL,
    base_currency_code     CHAR(3)         NOT NULL,
    refundable_base_amount DECIMAL(19, 4)  NOT NULL,
    applied_refund_pct     DECIMAL(5, 2)   NOT NULL,
    refund_currency_code   CHAR(3)         NOT NULL,
    refund_amount          DECIMAL(19, 4)  NOT NULL,
    exchange_rate          DECIMAL(18, 8)  NOT NULL DEFAULT 1.00000000,
    exchange_rate_source   VARCHAR(50)     NOT NULL DEFAULT 'ORIGINAL_PAYMENT_RATE',
    exchange_rate_at       DATETIME(6)     NOT NULL,

    provider_refund_ref    VARCHAR(255)    NULL,
    status                 ENUM('PENDING', 'PROCESSING', 'SUCCESS', 'FAILED', 'RECONCILIATION_REQUIRED')
                                           NOT NULL DEFAULT 'PENDING',
    reason                 VARCHAR(500)    NOT NULL,
    initiated_by_user_id   BIGINT UNSIGNED NOT NULL,
    failure_reason         VARCHAR(500)    NULL,
    retry_count            INT UNSIGNED    NOT NULL DEFAULT 0,
    version                BIGINT          NOT NULL DEFAULT 0,
    created_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    processed_at           DATETIME(6)     NULL,
    updated_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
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
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    refund_id           BIGINT UNSIGNED NOT NULL,
    previous_status     VARCHAR(30)     NULL,
    new_status          VARCHAR(30)     NOT NULL,
    actor_user_id       BIGINT UNSIGNED NULL,
    provider_refund_ref VARCHAR(255)    NULL,
    notes               TEXT            NULL,
    created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_refund_hist_refund (refund_id, created_at),
    CONSTRAINT fk_refund_hist_refund FOREIGN KEY (refund_id)
        REFERENCES refunds (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_refund_hist_actor FOREIGN KEY (actor_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
