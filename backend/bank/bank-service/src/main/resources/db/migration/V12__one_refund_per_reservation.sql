-- Refundacija (student 2): najvise jedan uspesan REFUND po rezervaciji, i na nivou baze.
-- Ponovljen zahtev (PSP ili plug-in posle timeout-a) zato ne moze dvaput da vrati isti novac.
CREATE UNIQUE INDEX uq_bank_transaction_one_refund
    ON bank_transaction (parent_tx_id)
    WHERE type = 'REFUND' AND status = 'SUCCEEDED';
