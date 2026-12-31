CREATE TABLE customers (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    customer_code VARCHAR(100) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    email         VARCHAR(255) NOT NULL,
    kyc_status    VARCHAR(32)  NOT NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_customers PRIMARY KEY (id),
    CONSTRAINT uk_customers_code UNIQUE (customer_code),
    CONSTRAINT uk_customers_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE accounts (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    account_number VARCHAR(64)    NOT NULL,
    customer_id    BIGINT         NOT NULL,
    account_type   VARCHAR(32)    NOT NULL,
    currency       VARCHAR(3)     NOT NULL,
    balance        DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
    status         VARCHAR(32)    NOT NULL,
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT uk_accounts_number UNIQUE (account_number),
    CONSTRAINT fk_accounts_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT chk_accounts_balance_non_negative CHECK (balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_accounts_customer_currency ON accounts (customer_id, currency);
CREATE INDEX idx_accounts_status ON accounts (status);

ALTER TABLE payments
    ADD COLUMN customer_entity_id BIGINT NULL,
    ADD COLUMN source_account_id BIGINT NULL,
    ADD COLUMN destination_account_id BIGINT NULL,
    ADD CONSTRAINT fk_payments_customer FOREIGN KEY (customer_entity_id) REFERENCES customers (id),
    ADD CONSTRAINT fk_payments_source_account FOREIGN KEY (source_account_id) REFERENCES accounts (id),
    ADD CONSTRAINT fk_payments_destination_account FOREIGN KEY (destination_account_id) REFERENCES accounts (id);

CREATE INDEX idx_payments_customer_entity ON payments (customer_entity_id);
CREATE INDEX idx_payments_source_account ON payments (source_account_id);
CREATE INDEX idx_payments_destination_account ON payments (destination_account_id);

CREATE TABLE ledger_transactions (
    id                     BIGINT         NOT NULL AUTO_INCREMENT,
    transaction_reference  VARCHAR(64)    NOT NULL,
    transaction_type       VARCHAR(32)    NOT NULL,
    payment_id             BIGINT         NULL,
    source_account_id      BIGINT         NULL,
    destination_account_id BIGINT         NULL,
    amount                 DECIMAL(19, 2) NOT NULL,
    currency               VARCHAR(3)     NOT NULL,
    status                 VARCHAR(32)    NOT NULL,
    description            VARCHAR(500)   NULL,
    failure_reason         VARCHAR(500)   NULL,
    idempotency_key        VARCHAR(128)   NULL,
    request_hash           VARCHAR(64)    NULL,
    created_at             TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_ledger_transactions PRIMARY KEY (id),
    CONSTRAINT uk_ledger_tx_reference UNIQUE (transaction_reference),
    CONSTRAINT uk_ledger_tx_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT fk_ledger_tx_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT fk_ledger_tx_source_account FOREIGN KEY (source_account_id) REFERENCES accounts (id),
    CONSTRAINT fk_ledger_tx_dest_account FOREIGN KEY (destination_account_id) REFERENCES accounts (id),
    CONSTRAINT chk_ledger_tx_amount_positive CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_ledger_tx_payment ON ledger_transactions (payment_id);
CREATE INDEX idx_ledger_tx_source_created ON ledger_transactions (source_account_id, created_at);
CREATE INDEX idx_ledger_tx_dest_created ON ledger_transactions (destination_account_id, created_at);

CREATE TABLE ledger_entries (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    transaction_id BIGINT         NOT NULL,
    account_id     BIGINT         NOT NULL,
    entry_type     VARCHAR(16)    NOT NULL,
    amount         DECIMAL(19, 2) NOT NULL,
    currency       VARCHAR(3)     NOT NULL,
    balance_after  DECIMAL(19, 2) NOT NULL,
    created_at     TIMESTAMP(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_ledger_entries PRIMARY KEY (id),
    CONSTRAINT fk_ledger_entries_tx FOREIGN KEY (transaction_id) REFERENCES ledger_transactions (id),
    CONSTRAINT fk_ledger_entries_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT chk_ledger_entries_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_ledger_entries_balance_non_negative CHECK (balance_after >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_ledger_entries_account_created ON ledger_entries (account_id, created_at, id);
CREATE INDEX idx_ledger_entries_tx ON ledger_entries (transaction_id);
