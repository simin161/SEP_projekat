-- Devizni racun za demo karticno placanje u evrima (student 2), npr. zona "Aerodrom".
-- Banka ne konvertuje karticna placanja: racun kartice mora biti u valuti placanja.
-- Karticu za ovaj racun ubacuje DemoCardSeeder, jer pan_enc i pan_hash zavise od kljuceva.
-- Broj racuna je izmisljen (oznaka banke 999), sa ispravnim kontrolnim brojem.

INSERT INTO bank_account (id, customer_id, account_number, currency, available, reserved) VALUES
    ('b0000000-0000-0000-0000-000000000004', 'a0000000-0000-0000-0000-000000000002',
     '999000000000004419', 'EUR', 1000.00, 0.00);
