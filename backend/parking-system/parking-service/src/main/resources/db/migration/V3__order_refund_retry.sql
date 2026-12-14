-- Refundacija (student 2): RefundJob ponavlja zahtev PSP-u dok ne uspe, sa sve duzim razmakom.
ALTER TABLE parking_order
    ADD COLUMN refund_attempts        INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN refund_next_attempt_at TIMESTAMP(6) WITH TIME ZONE;

-- Posao trazi samo porudzbine koje cekaju povracaj; ostale ne ulaze u indeks.
CREATE INDEX idx_parking_order_refund_due ON parking_order (refund_next_attempt_at)
    WHERE status = 'REFUND_REQUIRED';
