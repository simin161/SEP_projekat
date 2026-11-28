-- Test podaci za razvoj i demo. Lozinke su u BCrypt obliku (password_hash).
--   marko   / Marko123!   (racun sa 10.000 RSD)
--   petar   / Petar123!   (racun sa 500 RSD, za proveru "nema dovoljno sredstava")
--   parking / Parking123! (vlasnik racuna parking servisa, ne koristi mobilnu banku)
-- Brojevi racuna su izmisljeni (oznaka banke 999), sa ispravnim kontrolnim brojem.

INSERT INTO bank_customer (id, username, password_hash, full_name, created_at) VALUES
    ('a0000000-0000-0000-0000-000000000001', 'parking',
     '$2a$10$PSBfUYUHrl/nJdrbOmfF8.E4TU437m/jvMWnYf.k8dzBPDpN6caxq', 'Parking servis DOO', now()),
    ('a0000000-0000-0000-0000-000000000002', 'marko',
     '$2a$10$hcKaXSXuDEC0fJIvZznwI.K6lTc6nsJ0Tm0jxH6B/nmqW4Zd073tC', 'Marko Markovic', now()),
    ('a0000000-0000-0000-0000-000000000003', 'petar',
     '$2a$10$TYHpyY8lM3kb47N57e/obell3AjwgMOqLTS8zcT0EInNlIN0mi2sy', 'Petar Petrovic', now());

INSERT INTO bank_account (id, customer_id, account_number, currency, available, reserved) VALUES
    ('b0000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',
     '999000000000001121', 'RSD', 0.00, 0.00),
    ('b0000000-0000-0000-0000-000000000002', 'a0000000-0000-0000-0000-000000000002',
     '999000000000002285', 'RSD', 10000.00, 0.00),
    ('b0000000-0000-0000-0000-000000000003', 'a0000000-0000-0000-0000-000000000003',
     '999000000000003352', 'RSD', 500.00, 0.00);

-- Parking servis kao prodavac. Njegov racun i naziv idu u QR (polja R i N).
INSERT INTO bank_merchant (merchant_id, name, account_id, auth_type, active) VALUES
    ('PARKING-001', 'PARKING SERVIS DOO', 'b0000000-0000-0000-0000-000000000001', 'HMAC', TRUE);