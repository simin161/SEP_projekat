CREATE TABLE outbox_event (
    id           UUID         PRIMARY KEY,
    event_id     UUID         NOT NULL UNIQUE,
    type         VARCHAR(255) NOT NULL,
    topic        VARCHAR(255),
    message_key  VARCHAR(255),
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP(6) WITH TIME ZONE
);

-- Rows with a topic are relayed to Kafka by OutboxRelay; rows without one are left to other dispatchers (e.g. webhooks).
CREATE INDEX idx_outbox_event_kafka_pending ON outbox_event (created_at)
    WHERE topic IS NOT NULL AND published_at IS NULL;
