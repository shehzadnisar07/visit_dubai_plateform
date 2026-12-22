-- ============================================================================
-- V6: Transactional Outbox, Notifications, Support & Audit Module (7 Tables)
-- ============================================================================

CREATE TABLE outbox_events (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    event_uuid        BINARY(16)      NOT NULL,
    aggregate_type    VARCHAR(50)     NOT NULL,
    aggregate_id      BIGINT UNSIGNED NOT NULL,
    aggregate_version BIGINT          NULL,
    event_type        VARCHAR(100)    NOT NULL,
    payload_json      JSON            NOT NULL,
    status            ENUM('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED', 'DEAD_LETTER')
                                      NOT NULL DEFAULT 'PENDING',
    retry_count       INT UNSIGNED    NOT NULL DEFAULT 0,
    max_retries       INT UNSIGNED    NOT NULL DEFAULT 5,
    next_attempt_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    locked_by         VARCHAR(100)    NULL,
    locked_at         DATETIME(6)     NULL,
    last_error        TEXT            NULL,
    created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    published_at      DATETIME(6)     NULL,

    PRIMARY KEY (id),
    UNIQUE KEY uq_outbox_event_uuid (event_uuid),
    KEY idx_outbox_poll (status, next_attempt_at, locked_at),
    KEY idx_outbox_aggregate (aggregate_type, aggregate_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE notification_templates (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code          VARCHAR(100)    NOT NULL,
    channel       ENUM('EMAIL', 'IN_APP', 'SMS', 'WHATSAPP') NOT NULL,
    subject       VARCHAR(255)    NULL,
    body_template TEXT            NOT NULL,
    is_active     BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                  ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_notif_templates_code_channel (code, channel)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE notifications (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id           BIGINT UNSIGNED NOT NULL,
    application_id    BIGINT UNSIGNED NULL,
    template_id       BIGINT UNSIGNED NULL,
    outbox_event_id   BIGINT UNSIGNED NULL,
    channel           ENUM('EMAIL', 'IN_APP', 'SMS', 'WHATSAPP') NOT NULL,
    recipient_address VARCHAR(255)    NULL,
    subject           VARCHAR(255)    NULL,
    body              TEXT            NOT NULL,
    status            ENUM('PENDING', 'SENT', 'FAILED', 'READ') NOT NULL DEFAULT 'PENDING',
    retry_count       INT UNSIGNED    NOT NULL DEFAULT 0,
    sent_at           DATETIME(6)     NULL,
    read_at           DATETIME(6)     NULL,
    error_message     VARCHAR(500)    NULL,
    created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_notif_outbox_user_channel (outbox_event_id, user_id, channel),
    KEY idx_notif_user_created (user_id, created_at DESC),
    KEY idx_notif_status (status, created_at),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_notif_application FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_notif_template FOREIGN KEY (template_id)
        REFERENCES notification_templates (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_notif_outbox_event FOREIGN KEY (outbox_event_id)
        REFERENCES outbox_events (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE support_tickets (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id         BINARY(16)      NOT NULL,
    ticket_no         VARCHAR(30)     NOT NULL,
    customer_id       BIGINT UNSIGNED NOT NULL,
    application_id    BIGINT UNSIGNED NULL,
    assigned_staff_id BIGINT UNSIGNED NULL,
    subject           VARCHAR(200)    NOT NULL,
    status            ENUM('OPEN', 'IN_PROGRESS', 'WAITING_CUSTOMER', 'RESOLVED', 'CLOSED')
                                      NOT NULL DEFAULT 'OPEN',
    priority          ENUM('LOW', 'MEDIUM', 'HIGH', 'URGENT') NOT NULL DEFAULT 'MEDIUM',
    created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                      ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_support_tickets_public_id (public_id),
    UNIQUE KEY uq_support_tickets_no (ticket_no),
    KEY idx_support_tickets_customer (customer_id, created_at DESC),
    KEY idx_support_tickets_status_priority (status, priority, created_at),
    CONSTRAINT fk_support_tickets_customer FOREIGN KEY (customer_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_support_tickets_app FOREIGN KEY (application_id)
        REFERENCES applications (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_support_tickets_staff FOREIGN KEY (assigned_staff_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE support_ticket_messages (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ticket_id        BIGINT UNSIGNED NOT NULL,
    sender_user_id   BIGINT UNSIGNED NOT NULL,
    is_internal_note BOOLEAN         NOT NULL DEFAULT FALSE,
    message          TEXT            NOT NULL,
    created_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_support_msgs_ticket (ticket_id, created_at),
    CONSTRAINT fk_support_msgs_ticket FOREIGN KEY (ticket_id)
        REFERENCES support_tickets (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_support_msgs_sender FOREIGN KEY (sender_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE activity_logs (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_user_id BIGINT UNSIGNED NULL,
    action        VARCHAR(100)    NOT NULL,
    entity_type   VARCHAR(60)     NOT NULL,
    entity_id     BIGINT UNSIGNED NOT NULL,
    metadata_json JSON            NULL,
    ip_address    VARCHAR(45)     NULL,
    user_agent    VARCHAR(255)    NULL,
    created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    KEY idx_activity_entity (entity_type, entity_id, created_at DESC),
    KEY idx_activity_actor (actor_user_id, created_at DESC),
    CONSTRAINT fk_activity_actor FOREIGN KEY (actor_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE settings (
    setting_key        VARCHAR(100)    NOT NULL,
    setting_value      TEXT            NOT NULL,
    value_type         VARCHAR(30)     NOT NULL DEFAULT 'STRING',
    description        VARCHAR(255)    NULL,
    updated_by_user_id BIGINT UNSIGNED NULL,
    updated_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                       ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (setting_key),
    CONSTRAINT fk_settings_updated_by FOREIGN KEY (updated_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
