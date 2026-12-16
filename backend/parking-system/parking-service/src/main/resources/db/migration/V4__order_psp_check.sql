-- ReconciliationJob asks the PSP about orders still waiting for the payment result.
ALTER TABLE parking_order
    ADD COLUMN psp_next_check_at TIMESTAMP(6) WITH TIME ZONE;

-- The job reads only orders waiting for payment, oldest first; finished ones stay out of the index.
CREATE INDEX idx_parking_order_psp_check ON parking_order (created_at)
    WHERE status = 'PENDING_PAYMENT';
