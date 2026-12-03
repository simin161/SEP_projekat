-- Demo forme za kartično placanje (student 2), za testiranje stranice za unos kartice
-- pre nego sto PSP pocne da pravi prave forme. Migracije V4-V9 pripadaju studentu 4.
-- Linkove sa tokenom (PAYMENT_URL) ispisuje DemoCardSeeder pri pokretanju u profilu "local".

INSERT INTO payment_form (payment_id, merchant_id, method, stan, psp_timestamp,
                          amount, currency, status, expires_at, created_at)
VALUES
    -- 2001: obicno placanje, markova kartica ima dovoljno para
    ('2001', 'PARKING-001', 'CARD', 2001, '2026-12-03 12:00:00+00',
     350.00, 'RSD', 'NEW', '2027-12-31 23:59:59+00', '2026-12-03 12:00:00+00'),

    -- 2002: veci iznos, petrova kartica (500 RSD) nema dovoljno
    ('2002', 'PARKING-001', 'CARD', 2002, '2026-12-03 12:00:00+00',
     1200.00, 'RSD', 'NEW', '2027-12-31 23:59:59+00', '2026-12-03 12:00:00+00'),

    -- 2003: vec istekla, stranica mora da je odbije
    ('2003', 'PARKING-001', 'CARD', 2003, '2025-01-01 12:00:00+00',
     200.00, 'RSD', 'NEW', '2025-01-01 12:15:00+00', '2025-01-01 12:00:00+00');
