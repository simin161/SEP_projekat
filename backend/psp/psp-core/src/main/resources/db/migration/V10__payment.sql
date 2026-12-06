CREATE TABLE payment (
    id                    UUID           PRIMARY KEY,
    merchant_id           UUID           NOT NULL REFERENCES merchant (id),
    merchant_order_id     VARCHAR(255)   NOT NULL,
    amount                NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    currency              VARCHAR(3)     NOT NULL,
    merchant_timestamp    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    status                VARCHAR(255)   NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED')),
    global_transaction_id VARCHAR(255),
    expires_at            TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_at            TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    UNIQUE (merchant_id, merchant_order_id)
);

CREATE TABLE payment_attempt (
    id          UUID         PRIMARY KEY,
    payment_id  UUID         NOT NULL REFERENCES payment (id),
    method      VARCHAR(64)  NOT NULL CHECK (method IN ('CARD', 'IPS_QR')),
    status      VARCHAR(255) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'ERROR')),
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_payment_attempt_payment ON payment_attempt (payment_id);