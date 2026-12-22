-- ============================================================================
-- V4: Secure Document Management & Partner Submission Modules (4 Tables)
-- ============================================================================

CREATE TABLE application_documents (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id           BINARY(16)      NOT NULL,
    application_id      BIGINT UNSIGNED NOT NULL,
    passenger_id        BIGINT UNSIGNED NOT NULL,
    document_category   ENUM('APPLICANT_PII', 'SUPPORTING', 'FINAL_VISA') NOT NULL,
    document_type       VARCHAR(50)     NOT NULL,
    version_number      INT UNSIGNED    NOT NULL DEFAULT 1,
    is_latest           BOOLEAN         NOT NULL DEFAULT TRUE,

    original_filename   VARCHAR(255)    NOT NULL,
    storage_bucket      VARCHAR(100)    NOT NULL,
    quarantine_bucket   VARCHAR(100)    NULL,
    storage_object_key  VARCHAR(512)    NOT NULL,
    mime_type           VARCHAR(100)    NOT NULL,
    file_size_bytes     BIGINT UNSIGNED NOT NULL,
    sha256_checksum     CHAR(64)        NOT NULL,

    scan_status         ENUM('PENDING', 'SCANNING', 'CLEAN', 'INFECTED', 'SCAN_FAILED')
                                        NOT NULL DEFAULT 'PENDING',
    scanned_at          DATETIME(6)     NULL,
    scan_details        VARCHAR(255)    NULL,

    verification_status ENUM(
        'AWAITING_SCAN', 'QUARANTINED', 'PENDING_REVIEW',
        'VERIFIED', 'REJECTED', 'SUPERSEDED', 'NOT_REQUIRED'
    ) NOT NULL DEFAULT 'AWAITING_SCAN',
    verified_by_user_id BIGINT UNSIGNED NULL,
    verified_at         DATETIME(6)     NULL,
    rejection_reason    VARCHAR(500)    NULL,

    purge_status        ENUM('ACTIVE', 'PURGE_PENDING', 'PURGED', 'PURGE_FAILED')
                                        NOT NULL DEFAULT 'ACTIVE',
    purge_after         DATETIME(6)     NULL,
    purge_attempts      INT UNSIGNED    NOT NULL DEFAULT 0,
    purge_last_error    VARCHAR(500)    NULL,
    purged_at           DATETIME(6)     NULL,

    uploaded_by_user_id BIGINT UNSIGNED NOT NULL,
    created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                        ON UPDATE CURRENT_TIMESTAMP(6),

    latest_doc_guard    VARCHAR(100) GENERATED ALWAYS AS (
        IF(is_latest = TRUE, CONCAT(passenger_id, ':', document_type), NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_docs_public_id (public_id),
    UNIQUE KEY uq_docs_storage_key (storage_object_key),
    UNIQUE KEY uq_docs_passenger_type_ver (passenger_id, document_type, version_number),
    UNIQUE KEY uq_docs_latest_guard (latest_doc_guard),
    KEY idx_docs_scan_queue (scan_status, created_at),
    KEY idx_docs_purge_queue (purge_status, purge_after),
    KEY idx_docs_app_passenger (application_id, passenger_id),
    CONSTRAINT fk_docs_app_passenger FOREIGN KEY (application_id, passenger_id)
        REFERENCES application_passengers (application_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_docs_uploaded_by FOREIGN KEY (uploaded_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_docs_verified_by FOREIGN KEY (verified_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_docs_size_limit CHECK (file_size_bytes > 0 AND file_size_bytes <= 10485760)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE partners (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id         BINARY(16)      NOT NULL,
    code              VARCHAR(50)     NOT NULL,
    name              VARCHAR(150)    NOT NULL,
    license_number    VARCHAR(100)    NULL,
    contact_email     VARCHAR(255)    NULL,
    portal_url        VARCHAR(500)    NULL,
    supported_methods VARCHAR(100)    NOT NULL DEFAULT 'PORTAL,EMAIL',
    is_active         BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                      ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at        DATETIME(6)     NULL,

    active_code       VARCHAR(50) GENERATED ALWAYS AS (
        IF(deleted_at IS NULL, code, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_partners_public_id (public_id),
    UNIQUE KEY uq_partners_active_code (active_code),
    KEY idx_partners_active (is_active, deleted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE partner_submissions (
    id                     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id              BINARY(16)      NOT NULL,
    application_id         BIGINT UNSIGNED NOT NULL,
    passenger_id           BIGINT UNSIGNED NOT NULL,
    partner_id             BIGINT UNSIGNED NOT NULL,
    sequence_no            INT UNSIGNED    NOT NULL,
    submission_method      ENUM('PORTAL', 'EMAIL') NOT NULL,
    external_reference     VARCHAR(150)    NULL,
    submission_status      ENUM(
        'SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'FAILED', 'REASSIGNED'
    ) NOT NULL DEFAULT 'SUBMITTED',
    is_active              BOOLEAN         NOT NULL DEFAULT TRUE,
    submitted_by_user_id   BIGINT UNSIGNED NOT NULL,
    submitted_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    notes                  TEXT            NULL,
    version                BIGINT          NOT NULL DEFAULT 0,
    created_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                           ON UPDATE CURRENT_TIMESTAMP(6),

    active_passenger_guard BIGINT UNSIGNED GENERATED ALWAYS AS (
        IF(is_active = TRUE, passenger_id, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_partner_sub_public_id (public_id),
    UNIQUE KEY uq_partner_sub_pax_seq (passenger_id, sequence_no),
    UNIQUE KEY uq_partner_sub_partner_ext_ref (partner_id, external_reference),
    UNIQUE KEY uq_partner_sub_active_pax (active_passenger_guard),
    KEY idx_partner_sub_app (application_id, submission_status),
    CONSTRAINT fk_partner_sub_app_pax FOREIGN KEY (application_id, passenger_id)
        REFERENCES application_passengers (application_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_partner_sub_partner FOREIGN KEY (partner_id)
        REFERENCES partners (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_partner_sub_submitted_by FOREIGN KEY (submitted_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_partner_sub_active_status CHECK (
        NOT (is_active = TRUE AND submission_status IN ('APPROVED', 'REJECTED', 'FAILED', 'REASSIGNED'))
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE partner_submission_events (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    partner_submission_id BIGINT UNSIGNED NOT NULL,
    event_type            ENUM(
        'SUBMITTED', 'STATUS_UPDATED', 'DELAYED', 'FAILED', 'REASSIGNED', 'DECISION_RECEIVED'
    ) NOT NULL,
    previous_status       VARCHAR(30)     NULL,
    new_status            VARCHAR(30)     NOT NULL,
    actor_user_id         BIGINT UNSIGNED NULL,
    external_reference    VARCHAR(150)    NULL,
    notes                 TEXT            NULL,
    created_at            DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_partner_sub_events_sub (partner_submission_id, created_at),
    CONSTRAINT fk_partner_sub_events_sub FOREIGN KEY (partner_submission_id)
        REFERENCES partner_submissions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_partner_sub_events_actor FOREIGN KEY (actor_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
