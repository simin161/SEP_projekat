-- Korak 3 (POST /api/v1/attempts).
-- return_url: za CARD, salje se banci; treba i kad se poziv banci ponavlja posle greske.
-- qr_image: PNG (Base64) od banke; ponovljen zahtev sa istim attemptId mora da vrati isti odgovor.
ALTER TABLE card_payment ADD COLUMN return_url VARCHAR(2048);
ALTER TABLE card_payment ADD COLUMN qr_image   TEXT;
