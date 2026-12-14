-- Refundacija pokusaja (student 2). Jedan red po pokusaju: jedan pokusaj se vraca najvise jednom.
-- refund_id je ID refundacije u PSP-u, cuva se radi traga. Nije UNIQUE: jedna PSP refundacija moze da
-- obuhvati vise uspesnih pokusaja istog placanja.
CREATE TABLE card_refund (
    attempt_id            UUID         PRIMARY KEY REFERENCES card_payment (attempt_id),
    refund_id             UUID         NOT NULL,
    status                VARCHAR(255) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    -- Iznos i valuta kako ih je banka vratila (za QR u EUR to su dinari posle konverzije).
    amount                NUMERIC(14, 2),
    currency              CHAR(3),
    -- ID refund transakcije u banci.
    global_transaction_id VARCHAR(255),
    refunded_at           TIMESTAMP(6) WITH TIME ZONE,
    created_at            TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at            TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
