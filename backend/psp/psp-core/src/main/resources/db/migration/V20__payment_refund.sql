-- Refundacija placanja na zahtev prodavca (student 2). Najvise jedna po placanju: ponovljen zahtev
-- (prodavac ponavlja posle timeout-a) nastavlja istu refundaciju, ne pravi novu.
CREATE TABLE payment_refund (
    id          UUID         PRIMARY KEY,
    payment_id  UUID         NOT NULL UNIQUE REFERENCES payment (id),
    status      VARCHAR(255) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    refunded_at TIMESTAMP(6) WITH TIME ZONE,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
