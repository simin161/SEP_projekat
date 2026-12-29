ALTER TABLE payment_attempt DROP CONSTRAINT payment_attempt_status_check;
ALTER TABLE payment_attempt ADD CONSTRAINT payment_attempt_status_check
    CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'ERROR', 'REFUND_REQUIRED', 'REFUNDED'));