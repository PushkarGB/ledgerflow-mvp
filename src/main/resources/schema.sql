-- ============================================================================
-- LedgerFlow - Transaction-Safe Financial Ledger Schema
-- Database Target: PostgreSQL 14+
-- ============================================================================

-- Enable UUID generation extension
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- 1. Customers Table
CREATE TABLE IF NOT EXISTS customers
(
    customer_id  UUID PRIMARY KEY      DEFAULT uuid_generate_v4(),
    full_name    VARCHAR(100) NOT NULL,
    email        VARCHAR(150) NOT NULL UNIQUE,
    phone_number VARCHAR(20),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Accounts Table
CREATE TABLE IF NOT EXISTS accounts
(
    account_id     UUID PRIMARY KEY        DEFAULT uuid_generate_v4(),
    customer_id    UUID           NOT NULL,
    account_number VARCHAR(20)    NOT NULL UNIQUE,
    balance        NUMERIC(15, 2) NOT NULL DEFAULT 0.00,
    currency       VARCHAR(3)     NOT NULL DEFAULT 'INR',
    status         VARCHAR(15)    NOT NULL DEFAULT 'ACTIVE',
    version        BIGINT         NOT NULL DEFAULT 0, -- Optimistic locking counter
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Constraints
    CONSTRAINT fk_accounts_customer
        FOREIGN KEY (customer_id)
            REFERENCES customers (customer_id)
            ON DELETE RESTRICT,

    CONSTRAINT chk_account_balance_non_negative
        CHECK (balance >= 0.00),

    CONSTRAINT chk_account_status
        CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);

-- 3. Idempotency Keys Table
-- Purpose: Prevents duplicate request processing
CREATE TABLE IF NOT EXISTS idempotency_keys
(
    key_id           UUID PRIMARY KEY      DEFAULT uuid_generate_v4(),
    idempotency_key  VARCHAR(255) NOT NULL UNIQUE,
    status           VARCHAR(20)  NOT NULL DEFAULT 'IN_PROGRESS',
    request_hash     VARCHAR(64),
    response_payload JSONB,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at       TIMESTAMPTZ  NOT NULL,

    CONSTRAINT chk_idempotency_status
        CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'FAILED'))
);

-- 4. Transactions Table
CREATE TABLE IF NOT EXISTS transactions
(
    transaction_id         UUID PRIMARY KEY        DEFAULT uuid_generate_v4(),
    reference_id           VARCHAR(36)    NOT NULL UNIQUE,
    idempotency_key_id     UUID UNIQUE,
    source_account_id      UUID           NOT NULL,
    destination_account_id UUID           NOT NULL,
    amount                 NUMERIC(15, 2) NOT NULL,
    status                 VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    description            TEXT,
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Constraints
    CONSTRAINT fk_tx_idempotency
        FOREIGN KEY (idempotency_key_id)
            REFERENCES idempotency_keys (key_id)
            ON DELETE RESTRICT,

    CONSTRAINT fk_tx_source_account
        FOREIGN KEY (source_account_id)
            REFERENCES accounts (account_id)
            ON DELETE RESTRICT,

    CONSTRAINT fk_tx_dest_account
        FOREIGN KEY (destination_account_id)
            REFERENCES accounts (account_id)
            ON DELETE RESTRICT,

    CONSTRAINT chk_tx_amount_positive
        CHECK (amount > 0.00),

    CONSTRAINT chk_tx_different_accounts
        CHECK (source_account_id <> destination_account_id),

    CONSTRAINT chk_tx_status
        CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'REVERSED'))
);

-- 5. Ledger Entries Table (Immutable Audit Trail)
CREATE TABLE IF NOT EXISTS ledger_entries
(
    entry_id       UUID PRIMARY KEY        DEFAULT uuid_generate_v4(),
    transaction_id UUID           NOT NULL,
    account_id     UUID           NOT NULL,
    entry_type     VARCHAR(6)     NOT NULL,
    amount         NUMERIC(15, 2) NOT NULL,
    balance_after  NUMERIC(15, 2) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Constraints
    CONSTRAINT fk_ledger_transaction
        FOREIGN KEY (transaction_id)
            REFERENCES transactions (transaction_id)
            ON DELETE RESTRICT,

    CONSTRAINT fk_ledger_account
        FOREIGN KEY (account_id)
            REFERENCES accounts (account_id)
            ON DELETE RESTRICT,

    CONSTRAINT chk_ledger_entry_type
        CHECK (entry_type IN ('DEBIT', 'CREDIT')),

    CONSTRAINT chk_ledger_amount_positive
        CHECK (amount > 0.00),

    CONSTRAINT chk_ledger_balance_after_non_negative
        CHECK (balance_after >= 0.00)
);

-- Performance Indexes
CREATE INDEX IF NOT EXISTS idx_accounts_customer_id ON accounts (customer_id);

CREATE INDEX IF NOT EXISTS idx_idempotency_key_lookup ON idempotency_keys (idempotency_key);

CREATE INDEX IF NOT EXISTS idx_tx_source_account ON transactions (source_account_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_tx_dest_account ON transactions (destination_account_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ledger_account_created ON ledger_entries (account_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ledger_transaction_id ON ledger_entries (transaction_id);