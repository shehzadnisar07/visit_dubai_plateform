-- ============================================================================
-- V3: Application & Multi-Passenger Core Module (6 Tables)
-- ============================================================================

CREATE TABLE reference_sequences (
    prefix        VARCHAR(10)       NOT NULL,
    seq_year      SMALLINT UNSIGNED NOT NULL,
    current_value BIGINT UNSIGNED   NOT NULL DEFAULT 0,

    PRIMARY KEY (prefix, seq_year)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE applications (
    id                          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                   BINARY(16)      NOT NULL,
    reference_no                VARCHAR(30)     NULL,
    customer_id                 BIGINT UNSIGNED NOT NULL,
    visa_type_id                BIGINT UNSIGNED NOT NULL,
    primary_passenger_id        BIGINT UNSIGNED NULL,
    processing_tier             ENUM('STANDARD', 'EXPRESS') NOT NULL DEFAULT 'STANDARD',
    travel_date_from            DATE            NULL,
    travel_date_to              DATE            NULL,

    application_status          ENUM(
        'DRAFT', 'SUBMITTED', 'PAYMENT_PENDING', 'DOCUMENTS_UNDER_REVIEW',
        'DOCUMENTS_REQUIRED', 'VERIFIED', 'PROCESSING', 'UNDER_REVIEW',
        'APPROVED', 'REJECTED', 'COMPLETED', 'CANCELLED'
    ) NOT NULL DEFAULT 'DRAFT',

    payment_status              ENUM(
        'UNPAID', 'PARTIALLY_PAID', 'PENDING_VERIFICATION', 'PAID',
        'FAILED', 'PARTIALLY_REFUNDED', 'REFUNDED', 'CANCELLED'
    ) NOT NULL DEFAULT 'UNPAID',

    currency_code               CHAR(3)         NOT NULL DEFAULT 'AED',
    total_government_fee        DECIMAL(19, 4)  NULL,
    total_partner_fee           DECIMAL(19, 4)  NULL,
    total_service_fee           DECIMAL(19, 4)  NULL,
    total_tax_amount            DECIMAL(19, 4)  NULL,
    grand_total_amount          DECIMAL(19, 4)  NULL,
    pricing_locked_at           DATETIME(6)     NULL,

    submitted_at                DATETIME(6)     NULL,
    completed_at                DATETIME(6)     NULL,
    cancelled_at                DATETIME(6)     NULL,
    cancellation_reason         VARCHAR(500)    NULL,

    retention_policy_days       INT UNSIGNED    NOT NULL DEFAULT 180,
    retention_purge_after       DATETIME(6)     NULL,
    legal_hold                  BOOLEAN         NOT NULL DEFAULT FALSE,
    legal_hold_reason           VARCHAR(255)    NULL,
    legal_hold_set_by_user_id   BIGINT UNSIGNED NULL,
    legal_hold_set_at           DATETIME(6)     NULL,
    legal_hold_released_by_user_id BIGINT UNSIGNED NULL,
    legal_hold_released_at      DATETIME(6)     NULL,

    version                     BIGINT          NOT NULL DEFAULT 0,
    created_at                  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                                ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_applications_public_id (public_id),
    UNIQUE KEY uq_applications_reference_no (reference_no),
    KEY idx_applications_customer_created (customer_id, created_at DESC),
    KEY idx_applications_status_payment_created (application_status, payment_status, created_at DESC),
    KEY idx_applications_retention (legal_hold, retention_purge_after),
    CONSTRAINT fk_applications_customer FOREIGN KEY (customer_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_applications_visa_type FOREIGN KEY (visa_type_id)
        REFERENCES visa_types (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_applications_legal_hold_set_by FOREIGN KEY (legal_hold_set_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_applications_legal_hold_rel_by FOREIGN KEY (legal_hold_released_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_applications_primary_on_submit CHECK (
        application_status = 'DRAFT' OR primary_passenger_id IS NOT NULL
    ),
    CONSTRAINT chk_applications_travel_dates CHECK (
        travel_date_from IS NULL OR travel_date_to IS NULL OR travel_date_to >= travel_date_from
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE application_passengers (
    id                         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                  BINARY(16)      NOT NULL,
    application_id             BIGINT UNSIGNED NOT NULL,
    is_primary                 BOOLEAN         NOT NULL DEFAULT FALSE,

    first_name                 VARCHAR(100)    NOT NULL,
    last_name                  VARCHAR(100)    NOT NULL,
    date_of_birth              DATE            NOT NULL,
    gender                     ENUM('MALE', 'FEMALE', 'OTHER') NULL,
    nationality_code           CHAR(2)         NOT NULL,
    passport_number            VARCHAR(50)     NOT NULL,
    passport_issue_country     CHAR(2)         NOT NULL,
    passport_issue_date        DATE            NULL,
    passport_expiry_date       DATE            NOT NULL,
    email                      VARCHAR(255)    NULL,
    phone                      VARCHAR(30)     NULL,
    pii_anonymized_at          DATETIME(6)     NULL,

    processing_status          ENUM(
        'DRAFT', 'SUBMITTED', 'PAYMENT_PENDING', 'DOCUMENTS_UNDER_REVIEW',
        'DOCUMENTS_REQUIRED', 'VERIFIED', 'PROCESSING', 'UNDER_REVIEW',
        'APPROVED', 'REJECTED', 'COMPLETED', 'CANCELLED'
    ) NOT NULL DEFAULT 'DRAFT',
    decision_outcome           ENUM('PENDING', 'APPROVED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    decision_at                DATETIME(6)     NULL,
    decision_reason            VARCHAR(500)    NULL,

    visa_pricing_id            BIGINT UNSIGNED NULL,
    currency_code              CHAR(3)         NOT NULL DEFAULT 'AED',
    government_fee             DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    partner_fee                DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    service_fee                DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    tax_amount                 DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    total_amount               DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    refundable_service_fee_pct DECIMAL(5, 2)   NOT NULL DEFAULT 0.00,

    version                    BIGINT          NOT NULL DEFAULT 0,
    created_at                 DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                 DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                               ON UPDATE CURRENT_TIMESTAMP(6),

    primary_passenger_guard    BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(is_primary = TRUE, application_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_passengers_public_id (public_id),
    UNIQUE KEY uq_app_passenger (application_id, id),
    UNIQUE KEY uq_one_primary_passenger_per_app (primary_passenger_guard),
    KEY idx_passengers_passport (passport_issue_country, passport_number),
    KEY idx_passengers_app_status (application_id, processing_status),
    CONSTRAINT fk_passengers_application FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_passengers_visa_pricing FOREIGN KEY (visa_pricing_id)
        REFERENCES visa_pricing (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_passengers_total_math CHECK (
        total_amount = government_fee + partner_fee + service_fee + tax_amount
    ),
    CONSTRAINT chk_passengers_refund_pct CHECK (
        refundable_service_fee_pct >= 0 AND refundable_service_fee_pct <= 100
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE applications
    ADD CONSTRAINT fk_applications_primary_passenger
        FOREIGN KEY (id, primary_passenger_id)
        REFERENCES application_passengers (application_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT;

CREATE TABLE application_status_history (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    application_id           BIGINT UNSIGNED NOT NULL,
    previous_status          VARCHAR(40)     NULL,
    new_status               VARCHAR(40)     NOT NULL,
    changed_by_user_id       BIGINT UNSIGNED NULL,
    internal_note            TEXT            NULL,
    customer_visible_message VARCHAR(500)    NULL,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_app_status_hist_app (application_id, created_at),
    CONSTRAINT fk_app_status_hist_app FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_app_status_hist_actor FOREIGN KEY (changed_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE passenger_status_history (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    passenger_id             BIGINT UNSIGNED NOT NULL,
    previous_status          VARCHAR(40)     NULL,
    new_status               VARCHAR(40)     NOT NULL,
    changed_by_user_id       BIGINT UNSIGNED NULL,
    internal_note            TEXT            NULL,
    customer_visible_message VARCHAR(500)    NULL,
    created_at               DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_pax_status_hist_pax (passenger_id, created_at),
    CONSTRAINT fk_pax_status_hist_pax FOREIGN KEY (passenger_id)
        REFERENCES application_passengers (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_pax_status_hist_actor FOREIGN KEY (changed_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE staff_assignments (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    application_id        BIGINT UNSIGNED NOT NULL,
    staff_user_id         BIGINT UNSIGNED NOT NULL,
    assigned_by_user_id   BIGINT UNSIGNED NOT NULL,
    assignment_role       ENUM('DOCUMENT_VERIFIER', 'PROCESSING_STAFF') NOT NULL,
    is_active             BOOLEAN         NOT NULL DEFAULT TRUE,
    assigned_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    unassigned_at         DATETIME(6)     NULL,
    unassigned_by_user_id BIGINT UNSIGNED NULL,
    unassignment_reason   VARCHAR(500)    NULL,

    active_app_role_guard VARCHAR(64) GENERATED ALWAYS AS (
        IF(is_active = TRUE, CONCAT(application_id, ':', assignment_role), NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_staff_active_app_role (active_app_role_guard),
    KEY idx_staff_assignments_staff_active (staff_user_id, is_active),
    KEY idx_staff_assignments_app (application_id, assignment_role),
    CONSTRAINT fk_staff_assign_app FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_staff_assign_staff FOREIGN KEY (staff_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_staff_assign_by FOREIGN KEY (assigned_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_staff_unassign_by FOREIGN KEY (unassigned_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
