CREATE TABLE webhook_delivery (
    id              UUID         PRIMARY KEY,
    outbox_event_id UUID         NOT NULL UNIQUE REFERENCES outbox_event (id),
    merchant_id     UUID         NOT NULL REFERENCES merchant (id),
    status          VARCHAR(32)  NOT NULL CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED')),
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_error      VARCHAR(255),
    delivered_at    TIMESTAMP(6) WITH TIME ZONE
);

CREATE INDEX idx_webhook_delivery_due ON webhook_delivery (merchant_id, next_attempt_at)
    WHERE status = 'PENDING';
