ALTER TABLE payment_form ADD COLUMN original_amount NUMERIC(14, 2);
ALTER TABLE payment_form ADD COLUMN original_currency VARCHAR(3);
ALTER TABLE payment_form ADD COLUMN fx_rate NUMERIC(14, 6);