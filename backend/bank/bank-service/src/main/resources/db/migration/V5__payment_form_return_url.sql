-- Adresa na koju banka vraca kupca posle placanja karticom (salje je plugin pri pravljenju forme).
ALTER TABLE payment_form ADD COLUMN return_url VARCHAR(2048);