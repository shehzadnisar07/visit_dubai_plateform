-- ============================================================================
-- V2: Visa Catalogue & Configurable Pricing Module (3 Tables)
-- ============================================================================

CREATE TABLE visa_types (
    id                            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id                     BINARY(16)      NOT NULL,
    code                          VARCHAR(50)     NOT NULL,
    name                          VARCHAR(150)    NOT NULL,
    description                   TEXT            NULL,
    entry_type                    ENUM('SINGLE', 'MULTIPLE') NOT NULL,
    duration_days                 INT UNSIGNED    NOT NULL,
    validity_days                 INT UNSIGNED    NOT NULL,
    estimated_processing_days_min INT UNSIGNED    NOT NULL,
    estimated_processing_days_max INT UNSIGNED    NOT NULL,
    is_active                     BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at                    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                                  ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at                    DATETIME(6)     NULL,

    active_code                   VARCHAR(50) GENERATED ALWAYS AS (
        IF(deleted_at IS NULL, code, NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_visa_types_public_id (public_id),
    UNIQUE KEY uq_visa_types_active_code (active_code),
    KEY idx_visa_types_active (is_active, deleted_at),
    CONSTRAINT chk_visa_types_days CHECK (
        duration_days > 0
        AND validity_days > 0
        AND estimated_processing_days_min > 0
        AND estimated_processing_days_max >= estimated_processing_days_min
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE visa_requirements (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    visa_type_id     BIGINT UNSIGNED NOT NULL,
    nationality_code CHAR(2)         NULL,
    document_type    VARCHAR(50)     NOT NULL,
    rule_action      ENUM('REQUIRE', 'EXEMPT') NOT NULL DEFAULT 'REQUIRE',
    label            VARCHAR(150)    NOT NULL,
    instructions     TEXT            NULL,
    is_mandatory     BOOLEAN         NOT NULL DEFAULT TRUE,
    sort_order       INT             NOT NULL DEFAULT 0,
    created_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                     ON UPDATE CURRENT_TIMESTAMP(6),

    nationality_key  CHAR(2) GENERATED ALWAYS AS (
        COALESCE(nationality_code, '**')
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_visa_req_nat_doc (visa_type_id, nationality_key, document_type),
    KEY idx_visa_req_type_sort (visa_type_id, sort_order),
    CONSTRAINT fk_visa_req_visa_type FOREIGN KEY (visa_type_id)
        REFERENCES visa_types (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE visa_pricing (
    id                         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    visa_type_id               BIGINT UNSIGNED NOT NULL,
    nationality_code           CHAR(2)         NULL,
    processing_tier            ENUM('STANDARD', 'EXPRESS') NOT NULL DEFAULT 'STANDARD',
    age_group                  ENUM('ALL', 'ADULT', 'CHILD', 'INFANT') NOT NULL DEFAULT 'ALL',
    currency_code              CHAR(3)         NOT NULL,
    government_fee             DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    partner_fee                DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    service_fee                DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    tax_amount                 DECIMAL(19, 4)  NOT NULL DEFAULT 0.0000,
    refundable_service_fee_pct DECIMAL(5, 2)   NOT NULL DEFAULT 0.00,
    is_eligible                BOOLEAN         NOT NULL DEFAULT TRUE,
    is_active                  BOOLEAN         NOT NULL DEFAULT TRUE,
    effective_from             DATETIME(6)     NOT NULL,
    effective_to               DATETIME(6)     NULL,
    created_at                 DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                 DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                               ON UPDATE CURRENT_TIMESTAMP(6),

    nationality_key            CHAR(2) GENERATED ALWAYS AS (
        COALESCE(nationality_code, '**')
    ) STORED,
    open_ended_active_guard    VARCHAR(80) GENERATED ALWAYS AS (
        IF(is_active = TRUE AND effective_to IS NULL,
           CONCAT(visa_type_id, ':', COALESCE(nationality_code, '**'), ':', processing_tier, ':', age_group, ':', currency_code),
           NULL)
    ) STORED,

    PRIMARY KEY (id),
    UNIQUE KEY uq_visa_pricing_open_active (open_ended_active_guard),
    KEY idx_visa_pricing_lookup (visa_type_id, nationality_key, processing_tier, age_group, is_active, effective_from),
    CONSTRAINT fk_visa_pricing_visa_type FOREIGN KEY (visa_type_id)
        REFERENCES visa_types (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_visa_pricing_dates CHECK (effective_to IS NULL OR effective_to > effective_from),
    CONSTRAINT chk_visa_pricing_fees_nonneg CHECK (
        government_fee >= 0 AND partner_fee >= 0 AND service_fee >= 0 AND tax_amount >= 0
    ),
    CONSTRAINT chk_visa_pricing_refund_pct CHECK (
        refundable_service_fee_pct >= 0 AND refundable_service_fee_pct <= 100
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
