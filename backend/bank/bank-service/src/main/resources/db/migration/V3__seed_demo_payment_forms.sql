-- Demo forme za testiranje QR placanja dok PSP ne pravi prave forme.
-- Sve tri su za parking (PARKING-001), metoda IPS_QR.
-- RO u QR-u je "00" + payment_id (model 00), tako banka nalazi formu.

INSERT INTO payment_form (payment_id, merchant_id, method, stan, psp_timestamp,
                          amount, currency, status, qr_payload, expires_at, created_at)
VALUES
    -- 1001: obicno placanje, marko ima dovoljno para
    ('1001', 'PARKING-001', 'IPS_QR', 1, '2026-11-29 12:00:00+00',
     350.00, 'RSD', 'NEW',
     'K:PR|V:01|C:1|R:999000000000001121|N:PARKING SERVIS DOO|I:RSD350,00|SF:221|S:Parkiranje|RO:001001',
     '2027-12-31 23:59:59+00', '2026-11-29 12:00:00+00'),

    -- 1002: veci iznos, petar (500 RSD) nema dovoljno
    ('1002', 'PARKING-001', 'IPS_QR', 2, '2026-11-29 12:00:00+00',
     1200.00, 'RSD', 'NEW',
     'K:PR|V:01|C:1|R:999000000000001121|N:PARKING SERVIS DOO|I:RSD1200,00|SF:221|S:Parkiranje|RO:001002',
     '2027-12-31 23:59:59+00', '2026-11-29 12:00:00+00'),

    -- 1003: vec istekla, validator mora da je odbije
    ('1003', 'PARKING-001', 'IPS_QR', 3, '2025-01-01 12:00:00+00',
     200.00, 'RSD', 'NEW',
     'K:PR|V:01|C:1|R:999000000000001121|N:PARKING SERVIS DOO|I:RSD200,00|SF:221|S:Parkiranje|RO:001003',
     '2025-01-01 12:15:00+00', '2025-01-01 12:00:00+00');