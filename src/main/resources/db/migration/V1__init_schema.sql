CREATE TABLE payments (
    id                 BIGINT         NOT NULL AUTO_INCREMENT,
    payment_reference  VARCHAR(64)    NOT NULL,
    order_reference    VARCHAR(100)   NOT NULL,
    customer_id        VARCHAR(100)   NOT NULL,
    amount             DECIMAL(19, 2) NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    payment_method     VARCHAR(32)    NOT NULL,
    status             VARCHAR(32)    NOT NULL,
    failure_reason     VARCHAR(500)   NULL,
    attempt_count      INT            NOT NULL DEFAULT 1,
    idempotency_key    VARCHAR(128)   NULL,
    request_hash       VARCHAR(64)    NULL,
    version            BIGINT         NOT NULL DEFAULT 0,
    created_at         TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_payments PRIMARY KEY (id),
    CONSTRAINT uk_payments_reference UNIQUE (payment_reference),
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT chk_payments_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_payments_attempt_count CHECK (attempt_count >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_payments_order_reference ON payments (order_reference);
CREATE INDEX idx_payments_status_created ON payments (status, created_at);

CREATE TABLE payment_attempts (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    payment_id         BIGINT       NOT NULL,
    payment_reference  VARCHAR(64)  NOT NULL,
    attempt_number     INT          NOT NULL,
    status             VARCHAR(32)  NOT NULL,
    failure_reason     VARCHAR(500) NULL,
    created_at         TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_payment_attempts PRIMARY KEY (id),
    CONSTRAINT fk_payment_attempts_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT uk_payment_attempts_payment_num UNIQUE (payment_id, attempt_number),
    CONSTRAINT chk_payment_attempts_num CHECK (attempt_number >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_payment_attempts_reference ON payment_attempts (payment_reference, attempt_number);

CREATE TABLE outbox_events (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    event_id           VARCHAR(36)   NOT NULL,
    aggregate_type     VARCHAR(64)   NOT NULL,
    aggregate_id       VARCHAR(64)   NOT NULL,
    aggregate_sequence BIGINT        NOT NULL,
    event_type         VARCHAR(64)   NOT NULL,
    schema_version     INT           NOT NULL DEFAULT 1,
    payload            TEXT          NOT NULL,
    status             VARCHAR(32)   NOT NULL,
    retry_count        INT           NOT NULL DEFAULT 0,
    next_attempt_at    TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    lease_token        VARCHAR(64)   NULL,
    lease_expires_at   TIMESTAMP(6)  NULL,
    last_error         VARCHAR(1000) NULL,
    published_at       TIMESTAMP(6)  NULL,
    created_at         TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_outbox_events PRIMARY KEY (id),
    CONSTRAINT uk_outbox_event_id UNIQUE (event_id),
    CONSTRAINT uk_outbox_aggregate_seq UNIQUE (aggregate_id, aggregate_sequence)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_outbox_status_next_attempt ON outbox_events (status, next_attempt_at, id);
CREATE INDEX idx_outbox_lease_expires ON outbox_events (status, lease_expires_at);

CREATE TABLE consumed_payment_events (
    id                 BIGINT         NOT NULL AUTO_INCREMENT,
    event_id           VARCHAR(36)    NOT NULL,
    event_type         VARCHAR(64)    NOT NULL,
    payment_reference  VARCHAR(64)    NOT NULL,
    order_reference    VARCHAR(100)   NOT NULL,
    payment_status     VARCHAR(32)    NOT NULL,
    amount             DECIMAL(19, 2) NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    attempt_number     INT            NOT NULL,
    schema_version     INT            NOT NULL DEFAULT 1,
    payload            TEXT           NOT NULL,
    topic              VARCHAR(128)   NOT NULL,
    kafka_partition    INT            NULL,
    kafka_offset       BIGINT         NULL,
    event_occurred_at  TIMESTAMP(6)   NOT NULL,
    consumed_at        TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_consumed_payment_events PRIMARY KEY (id),
    CONSTRAINT uk_consumed_events_event_id UNIQUE (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_consumed_events_payment_ref ON consumed_payment_events (payment_reference, consumed_at);
CREATE INDEX idx_consumed_events_consumed_at ON consumed_payment_events (consumed_at, id);
