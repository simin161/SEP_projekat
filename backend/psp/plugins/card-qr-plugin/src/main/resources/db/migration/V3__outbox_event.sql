-- Korak 4: transactional outbox. Rezultat pokusaja se upisuje ovde U ISTOJ transakciji kao promena
-- statusa u card_payment; poseban posao (korak 5) cita neposlate redove i salje ih u Kafku.
CREATE TABLE outbox_event (
    id             UUID         PRIMARY KEY,            -- eventId u Kafka poruci
    aggregate_id   UUID         NOT NULL,               -- attemptId = kljuc Kafka poruke
    event_type     VARCHAR(64)  NOT NULL,               -- AttemptResult
    topic          VARCHAR(255) NOT NULL,
    payload        TEXT         NOT NULL,               -- JSON tacno kako ide u Kafku
    created_at     TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    published_at   TIMESTAMP(6) WITH TIME ZONE,         -- NULL = jos nije poslato
    publish_attempts INT        NOT NULL DEFAULT 0,
    -- Jedan konacan rezultat po pokusaju (ugovor sekcija 3), i na nivou baze.
    UNIQUE (aggregate_id, event_type)
);

-- Publisher trazi samo neposlate, najstarije prve; parcijalni indeks ostaje mali.
CREATE INDEX idx_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;
