# Demo: plaćanje QR-om i karticom od početka do kraja (plug-in + banka + Kafka)

Za demo i za povezivanje PSP core-a sa card-qr plug-inom. Sve je provereno lokalno 6. 12. 2026.
Dok PSP core nema tok plaćanja, njegovu ulogu glumi [`demo/psp-sim.ps1`](demo/psp-sim.ps1): potpisuje
zahtev potpuno isto kao što PSP treba (ugovor: [`plugin-psp-ugovor.md`](plugin-psp-ugovor.md)).

```
PSP (psp-sim.ps1) --HMAC--> plug-in :8083 --HMAC--> banka :8086 (forma, QR / PAYMENT_URL)
kupac: mobilna banka (QR) ili stranica banke (kartica)
banka --callback--> plug-in --potpisan status--> banka     (callback je samo okidač)
plug-in --outbox--> Kafka psp.attempt-results (ključ = attemptId) --> PSP
```

## 1. Pokretanje

Potrebno: Docker Desktop, JDK 25 (ili 23 uz `-Djava.version=23`), `.env` u `backend/psp` i
`backend/bank` (kopija `.env.example`).

```powershell
cd backend/psp;  docker compose up -d postgres kafka kafka-init
cd ../bank;      docker compose up -d postgres
```

Dva terminala:
```powershell
cd backend/bank/bank-service
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```
```powershell
cd backend/psp/plugins/card-qr-plugin
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

Treći terminal, consumer (glumi PSP koji čita rezultate):
```powershell
docker exec -it sep-psp-dev-kafka-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic psp.attempt-results --property print.key=true --property print.headers=true
```

Provera da plug-in radi:
```powershell
Invoke-RestMethod http://localhost:8083/capabilities
```
→ `methods: CARD, IPS_QR`, `currencies: RSD, EUR, USD`, `version: 0.1.0`.

## 2. QR (IPS)

```powershell
.\docs\student2\demo\psp-sim.ps1 -Method IPS_QR -Amount 350
```
→ `HTTP 201`, `action: SHOW_QR`, `qrText` (`K:PR|V:01|...|RO:00<paymentId>`), `qrImage` (PNG, Base64).
PSP prikazuje `qrImage`; kupac ga skenira mobilnom bankom (`mobile/mobile-bank`, Android) ili:

```powershell
$qr = '<qrText iz odgovora>'
$login = Invoke-RestMethod -Method Post http://localhost:8086/api/mobile/auth/login -ContentType 'application/json' -Body '{"username":"marko","password":"Marko123!"}'
Invoke-RestMethod -Method Post http://localhost:8086/api/mobile/payments/qr/pay -ContentType 'application/json' -Headers @{ Authorization = "Bearer $($login.accessToken)" } -Body (@{ qrText = $qr } | ConvertTo-Json)
```
→ `SUCCEEDED`. Za 1–2 s u consumer-u stiže poruka sa `"status":"SUCCEEDED"` i `globalTransactionId`.

Stanje i bez Kafke:
```powershell
.\docs\student2\demo\psp-sim.ps1 -Status <attemptId>
```

EUR: `-Currency EUR -Amount 10` → banka preračuna u RSD (QR sadrži RSD iznos).

## 3. Kartica

```powershell
.\docs\student2\demo\psp-sim.ps1 -Method CARD -Amount 420.50 -ReturnUrl http://localhost:5173/checkout/demo
```
→ `action: REDIRECT`, `redirectUrl: http://localhost:8086/pay/card/<paymentId>?t=...`. PSP preusmeri
kupca tamo. Posle plaćanja stranica banke ima dugme **Back to merchant** na `returnUrl`; ishod PSP
dobija iz Kafke, ne iz tog linka.

Demo kartice (javni test brojevi; CVV ispiše banka pri startu, linija `Demo card ...`; vrednosti ispod
važe za lokalne ključeve iz `application-local.yml`):

| kartica | ime | istek | CVV | račun | za scenario |
| --- | --- | --- | --- | --- | --- |
| `4111 1111 1111 1111` | MARKO MARKOVIC | 12/29 | 189 | marko, 10.000 RSD | uspeh |
| `5555 5555 5555 4444` | PETAR PETROVIC | 06/28 | 147 | petar, 500 RSD | nedovoljno novca (iznos > stanje) |
| `4012 8888 8888 1881` | MARKO MARKOVIC | 01/25 | 341 | marko | istekla kartica |
| `5105 1051 0510 5100` | MARKO MARKOVIC | 12/29 | 457 | marko | blokirana kartica |

Jedan link = jedan pokušaj: posle bilo kog neuspeha forma je potrošena, banka šalje `FAILED`, PSP
pravi nov pokušaj (nov `attemptId`) ako kupac hoće ponovo.

## 4. Šta je provereno 6. 12.

| scenario | banka | plug-in | Kafka |
| --- | --- | --- | --- |
| QR 350 RSD, marko (mobilni API) | `SUCCEEDED` | `SUCCEEDED`, GTID | `SUCCEEDED` |
| kartica 420,50 RSD, petar | `SUCCEEDED`, dugme na `returnUrl` | `SUCCEEDED` | `SUCCEEDED` |
| kartica 200 RSD, petar (ostalo ~79) | „Insufficient funds” | `FAILED` | `FAILED` |
| isti `attemptId` poslat ponovo | ista forma | `200` (ne `201`), isti odgovor | — |
| pogrešan CVV (korak 8) | „Card details are invalid”, link potrošen | `FAILED` | `FAILED` |
| plug-in ugašen u trenutku plaćanja (korak 6) | callback ne uspe | reconciler → `SUCCEEDED` | `SUCCEEDED` |
| Kafka ugašena (korak 5) | `SUCCEEDED` | `SUCCEEDED`, poruka čeka u outbox-u | stigne kad se Kafka vrati |

## 5. Za povezivanje PSP core-a (Vasilije)

1. **Poziv plug-ina:** `POST {plugin.base_url}/api/v1/attempts`, telo i potpis kao u ugovoru
   (sekcija 1–2) — `psp-sim.ps1` je referentna implementacija potpisa. `base_url` je u `psp_db.plugin`
   (seed: `http://localhost:8083`). Ključ: `PSP_API_SECRET` u plug-inu = isti u PSP-u
   (lokalno `dev-psp-plugin-secret-change-me`).
2. **`attemptId`** = ID reda u `payment_attempt`; ponovljen poziv sa istim ID-jem je bezbedan
   (vraća isto). Timeout ka plug-inu: read 10 s (plug-in čeka banku najviše 8 s).
3. **Odgovor:** `SHOW_QR` → prikaži `qrImage` (`<img src="data:image/png;base64,...">`);
   `REDIRECT` → preusmeri na `redirectUrl`.
4. **Rezultat:** consumer na `psp.attempt-results` (ključ `attemptId`, JSON vrednost, zaglavlja
   `eventId`, `eventType=AttemptResult`). Isporuka je *at-least-once*: obradi idempotentno po
   `eventId` (ili po `attemptId` + konačan status), pa tek onda webhook parkingu.
5. **Checkout posle kartice:** kupac se vraća na `returnUrl`; stranica čita stanje iz PSP baze
   (ili rezervno `GET /api/v1/attempts/{id}` na plug-inu).

## 6. Česti problemi

| simptom | uzrok |
| --- | --- |
| `HTTP 401 Invalid signature` | drugi ključ, sat razlike > 5 min, ili potpisano telo ≠ poslato telo |
| `HTTP 502` od plug-ina | banka ne radi; isti zahtev kasnije ponovo (isti `attemptId`) |
| poruka ne stiže u Kafku | Kafka dole → čeka u `card_db.outbox_event`, ode sama |
| kartica „Card details are invalid” | pogrešan CVV/ime/istek, ili druga demo baza (CVV zavisi od ključeva) |
| `This payment link has already been used` | jedan pokušaj po linku; napravi nov pokušaj |
