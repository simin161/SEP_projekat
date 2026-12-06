-- Korak 6: reconciler. Kad sme sledeci put da pita banku za ovaj pokusaj (NULL = odmah, cim je dovoljno star).
-- Postavlja se kad reconciler "uzme" pokusaj, pa druga instanca plug-ina (HA) ne pita banku za isti u isto vreme.
ALTER TABLE card_payment ADD COLUMN next_check_at TIMESTAMP(6) WITH TIME ZONE;

-- Reconciler trazi samo otvorene pokusaje; zatvorenih ce biti mnogo vise, pa je indeks parcijalan.
CREATE INDEX idx_card_payment_open ON card_payment (updated_at)
    WHERE status IN ('INITIATED', 'PENDING', 'ERROR');
