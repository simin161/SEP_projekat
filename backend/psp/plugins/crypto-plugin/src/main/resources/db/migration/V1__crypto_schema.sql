CREATE TABLE hd_wallet (
    id         UUID         PRIMARY KEY,
    network    VARCHAR(32)  NOT NULL,
    xpub       VARCHAR(120) NOT NULL,
    next_index INT          NOT NULL DEFAULT 0 CHECK (next_index >= 0),
    UNIQUE (network, xpub)
);

CREATE TABLE crypto_payment (
    attempt_id       UUID           PRIMARY KEY,
    wallet_id        UUID           NOT NULL REFERENCES hd_wallet (id),
    derivation_index INT            NOT NULL,
    address          VARCHAR(42)    NOT NULL UNIQUE,
    asset            VARCHAR(16)    NOT NULL,
    amount           NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    currency         CHAR(3)        NOT NULL,
    eth_price        NUMERIC(20, 8) NOT NULL CHECK (eth_price > 0),
    expected_wei     NUMERIC(38, 0) NOT NULL CHECK (expected_wei > 0),
    status           VARCHAR(32)    NOT NULL
        CHECK (status IN ('AWAITING', 'CONFIRMED', 'FAILED', 'EXPIRED')),
    tx_hash          VARCHAR(66),
    expires_at       TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    settle_by        TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_at       TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at       TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    UNIQUE (wallet_id, derivation_index)
);

CREATE INDEX idx_crypto_payment_status ON crypto_payment (status, expires_at);

CREATE TABLE outbox_event (
    id               UUID         PRIMARY KEY,
    aggregate_id     UUID         NOT NULL,
    event_type       VARCHAR(64)  NOT NULL,
    topic            VARCHAR(255) NOT NULL,
    payload          TEXT         NOT NULL,
    created_at       TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    published_at     TIMESTAMP(6) WITH TIME ZONE,
    publish_attempts INT          NOT NULL DEFAULT 0,
    UNIQUE (aggregate_id, event_type)
);

CREATE INDEX idx_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;
