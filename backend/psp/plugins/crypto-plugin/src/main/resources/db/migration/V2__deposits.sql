CREATE TABLE crypto_deposit (
    tx_hash      VARCHAR(66)    PRIMARY KEY,
    attempt_id   UUID           NOT NULL REFERENCES crypto_payment (attempt_id),
    sender       VARCHAR(42)    NOT NULL,
    wei          NUMERIC(38, 0) NOT NULL CHECK (wei > 0),
    block_number BIGINT         NOT NULL,
    block_time   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    status       VARCHAR(32)    NOT NULL
        CHECK (status IN ('SEEN', 'ACCEPTED', 'TO_RETURN', 'IGNORED', 'DROPPED')),
    created_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE chain_cursor (
    network         VARCHAR(32) PRIMARY KEY,
    last_block      BIGINT      NOT NULL,
    last_block_time TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
