
CREATE TABLE bank_customer (
    id            UUID         PRIMARY KEY,
    username      VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(255) NOT NULL,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE bank_account (
    id             UUID           PRIMARY KEY,
    customer_id    UUID           NOT NULL REFERENCES bank_customer (id),
    account_number VARCHAR(18)    NOT NULL UNIQUE CHECK (account_number ~ '^[0-9]{18}$'),
    currency       CHAR(3)        NOT NULL,
    available      NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (available >= 0),
    reserved       NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    version        BIGINT         NOT NULL DEFAULT 0
);

CREATE INDEX idx_bank_account_customer ON bank_account (customer_id);

CREATE TABLE card (
    id           UUID         PRIMARY KEY,
    account_id   UUID         NOT NULL REFERENCES bank_account (id),
    pan_hash     BYTEA        NOT NULL UNIQUE,
    pan_enc      BYTEA        NOT NULL,
    pan_last4    CHAR(4)      NOT NULL,
    holder_name  VARCHAR(255) NOT NULL,
    expiry_month SMALLINT     NOT NULL CHECK (expiry_month BETWEEN 1 AND 12),
    expiry_year  SMALLINT     NOT NULL,
    service_code CHAR(3)      NOT NULL,
    status       VARCHAR(255) NOT NULL CHECK (status IN ('ACTIVE', 'BLOCKED')),
    created_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_card_account ON card (account_id);

CREATE TABLE bank_merchant (
    merchant_id      VARCHAR(255) PRIMARY KEY,
    name             VARCHAR(255) NOT NULL,
    account_id       UUID         NOT NULL REFERENCES bank_account (id),
    auth_type        VARCHAR(255) NOT NULL CHECK (auth_type IN ('HMAC', 'CERT')),
    hmac_secret_enc  BYTEA,
    cert_fingerprint VARCHAR(255),
    active           BOOLEAN      NOT NULL DEFAULT TRUE
);


CREATE TABLE payment_form (
    payment_id         VARCHAR(23)    PRIMARY KEY CHECK (payment_id ~ '^[0-9]+$'),
    merchant_id        VARCHAR(255)   NOT NULL REFERENCES bank_merchant (merchant_id),
    method             VARCHAR(255)   NOT NULL CHECK (method IN ('CARD', 'IPS_QR')),
    stan               BIGINT         NOT NULL,
    psp_timestamp      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    currency           CHAR(3)        NOT NULL,
    status             VARCHAR(255)   NOT NULL CHECK (status IN ('NEW', 'USED', 'EXPIRED')),
    payment_token_hash VARCHAR(255),
    qr_payload         TEXT,
    expires_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    used_at            TIMESTAMP(6) WITH TIME ZONE,
    created_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    UNIQUE (merchant_id, stan, psp_timestamp)
);

CREATE TABLE bank_transaction (
    id                    UUID           PRIMARY KEY,
    payment_id            VARCHAR(23)    NOT NULL REFERENCES payment_form (payment_id),
    type                  VARCHAR(255)   NOT NULL CHECK (type IN ('RESERVATION', 'REVERSAL', 'REFUND')),
    status                VARCHAR(255)   NOT NULL CHECK (status IN ('SUCCEEDED', 'FAILED')),
    account_id            UUID           REFERENCES bank_account (id),
    card_id               UUID           REFERENCES card (id),
    parent_tx_id          UUID           REFERENCES bank_transaction (id),
    amount                NUMERIC(14, 2) NOT NULL,
    currency              CHAR(3)        NOT NULL,
    global_transaction_id VARCHAR(255)   UNIQUE,
    acquirer_timestamp    TIMESTAMP(6) WITH TIME ZONE,
    failure_reason        VARCHAR(255),
    created_at            TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_bank_transaction_payment ON bank_transaction (payment_id);
CREATE INDEX idx_bank_transaction_account ON bank_transaction (account_id);

CREATE UNIQUE INDEX uq_bank_transaction_one_reservation
    ON bank_transaction (payment_id)
    WHERE type = 'RESERVATION' AND status = 'SUCCEEDED';