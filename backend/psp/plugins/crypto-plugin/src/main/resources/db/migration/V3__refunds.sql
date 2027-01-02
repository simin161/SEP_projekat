CREATE TABLE crypto_refund (
    deposit_tx_hash VARCHAR(66)    PRIMARY KEY REFERENCES crypto_deposit (tx_hash),
    refund_id       UUID,
    wallet          VARCHAR(42)    NOT NULL,
    recipient       VARCHAR(42)    NOT NULL,
    wei             NUMERIC(38, 0) NOT NULL CHECK (wei > 0),
    nonce           BIGINT         NOT NULL CHECK (nonce >= 0),
    signed_tx       TEXT           NOT NULL,
    refund_tx_hash  VARCHAR(66)    NOT NULL UNIQUE,
    status          VARCHAR(32)    NOT NULL CHECK (status IN ('SENT', 'CONFIRMED', 'FAILED')),
    created_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    confirmed_at    TIMESTAMP(6) WITH TIME ZONE,
    UNIQUE (wallet, nonce)
);

CREATE INDEX idx_crypto_refund_sent ON crypto_refund (nonce) WHERE status = 'SENT';
