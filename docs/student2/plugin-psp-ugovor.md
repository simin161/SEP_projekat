# Ugovor PSP core ↔ card-qr plug-in (predlog, 5. 12. 2026)

Ko: PSP core (Vasilije) i card-qr plug-in (Maksim). Važi za metode `CARD` i `IPS_QR`.
Ugovor sa bankom je u [`banka-api-za-plugin.md`](banka-api-za-plugin.md).

Ukratko:
1. **PSP → plug-in**: `POST {plugin.base_url}/api/v1/attempts` (HMAC potpis). Plug-in napravi
   formu u banci i vrati šta checkout treba da prikaže: QR ili link za karticu.
2. **Plug-in → PSP**: konačan rezultat pokušaja ide preko Kafke, tema `psp.attempt-results`,
   ključ poruke `attemptId`.
3. (rezerva) **PSP → plug-in**: `GET {plugin.base_url}/api/v1/attempts/{attemptId}`, trenutno
   stanje pokušaja kod plug-ina.

`plugin.base_url` je već u PSP bazi (`plugin.base_url`, lokalno `http://localhost:8083` za
`card-qr`).

```
kupac        PSP core                    card-qr plug-in             banka
  | klik QR/kartica |                           |                        |
  |---------------->| POST /api/v1/attempts --->| POST /payment-forms -->|
  |                 |<-- SHOW_QR / REDIRECT ----|<-- 201 forma ----------|
  |<-- QR / redirect|                           |                        |
  |  plati u banci ---------------------------------------------------->|
  |                 |                           |<-- callback ----------|
  |                 |<== Kafka psp.attempt-results (SUCCEEDED/FAILED) ==|
  |                 |-- webhook parkingu        |                        |
```

## 1. PSP → plug-in: napravi pokušaj

`POST /api/v1/attempts`, `Content-Type: application/json`, sa HMAC zaglavljima (sekcija 2).

### 1.1 Zahtev

```json
{
  "attemptId": "5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c",
  "method": "CARD",
  "amount": 350.00,
  "currency": "RSD",
  "bankMerchantId": "PARKING-001",
  "returnUrl": "http://localhost:8082/checkout/7d0a.../return?attempt=5f1c2b9e-..."
}
```

| polje | pravilo |
| --- | --- |
| attemptId | obavezno, UUID. **PSP ga generiše**, to je ID reda u `payment_attempt`. Ujedno je ključ idempotentnosti (1.3) |
| method | obavezno, `CARD` ili `IPS_QR` |
| amount | obavezno, > 0, najviše 2 decimale. Šalje se u **originalnoj valuti**, plug-in i PSP ne konvertuju (za QR banka sama prebaci u RSD) |
| currency | obavezno, 3 velika slova (`RSD`, `EUR`, `USD`) |
| bankMerchantId | obavezno, MERCHANT_ID prodavca kod banke = `merchant_method.provider_merchant_id` za taj metod |
| returnUrl | za `CARD` obavezno, za `IPS_QR` se ignoriše; najviše 2048 znakova. Kuda banka vraća browser kupca posle plaćanja karticom |

### 1.2 Odgovor `201 Created` (prvi put) ili `200 OK` (ponovljen isti zahtev)

`IPS_QR`:
```json
{
  "attemptId": "5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c",
  "action": "SHOW_QR",
  "redirectUrl": null,
  "qrText": "K:PR|V:01|C:1|R:...|I:RSD350,00|SF:221|S:Parkiranje|RO:00100007",
  "qrImage": "iVBORw0KGgo...",
  "expiresAt": "2026-12-05T12:15:00Z"
}
```

`CARD`:
```json
{
  "attemptId": "5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c",
  "action": "REDIRECT",
  "redirectUrl": "http://localhost:8086/pay/card/100008?t=Xk3...",
  "qrText": null,
  "qrImage": null,
  "expiresAt": "2026-12-05T12:15:00Z"
}
```

- `SHOW_QR`: checkout prikaže `qrImage` (PNG 300×300, Base64 **bez** prefiksa, dodati
  `data:image/png;base64,` u `<img src>`) i odbrojavanje do `expiresAt`, pa čeka rezultat (sekcija 3).
- `REDIRECT`: checkout pošalje browser na `redirectUrl` (302 ili `window.location`). Link je
  potpisan i važi do `expiresAt` (15 min).
- Povratak na `returnUrl` **nije dokaz plaćanja**: tamo PSP prikaže „obrađuje se” i čeka rezultat
  iz Kafke (ili pita GET iz sekcije 4).

### 1.3 Idempotentnost

- Isti `attemptId` + isto telo → plug-in **ne pravi novu formu** u banci, vraća isti odgovor
  (`200`). PSP zato sme da ponovi zahtev posle timeout-a ili greške u mreži, **sa istim
  `attemptId`**.
- Isti `attemptId` sa drugačijim `method`/`amount`/`currency`/`bankMerchantId` → `409`.
- Novi pokušaj (kupac bira drugi metod ili ponovo) = **novi `attemptId`**. Jedna forma u banci
  dozvoljava samo jedan pokušaj plaćanja (spec 4.d), pa ponovo plaćanje uvek ide sa novim
  pokušajem.

### 1.4 Greške (`ProblemDetail`: `{"type","title","status","detail","instance"}`)

| kod | detail | kada | šta PSP radi |
| --- | --- | --- | --- |
| 400 | `Invalid request fields` | validacija | bug kod PSP-a, ne ponavljati |
| 401 | `Invalid signature` | nema/loš potpis, vreme van ±5 min | proveriti ključ i sat |
| 409 | `Attempt already exists with different data` | 1.3 | ne ponavljati |
| 422 | `Rejected by bank` | banka vratila 400 (nepoznat prodavac, nema kursa...) | pokušaj FAILED, kupcu ponuditi drugi metod |
| 502 | `Bank unavailable` | banka ne odgovara / 5xx | sme ponovo sa **istim** `attemptId` |

Predlog timeout-a na strani PSP-a: connect 2 s, read 10 s.

## 2. Potpis PSP → plug-in (HMAC, ista šema kao plug-in → banka)

Plug-in tako za proveru koristi isti kod kojim potpisuje zahteve ka banci, a Vasilije već ima
`PspSignatureVerifier` u banci kao uzor.

- zaglavlja: `X-Timestamp` (Unix sekunde) i `X-Signature`
- `X-Signature = Base64( HMAC-SHA256( ključ, canonical ) )`, ključ kao UTF-8 bajtovi
- `canonical = "POST\n" + PATH + "\n" + X-Timestamp + "\n" + hex(SHA-256(telo))`
  - `PATH` bez hosta i query-ja: `/api/v1/attempts`
  - `hex` malim slovima; telo tačno onako kako ide na žicu (potpisuje se String, ne objekat)
- prozor ±300 s; svaka greška → `401 Invalid signature`
- **ključ je poseban** od ključa plug-in ↔ banka:
  - PSP: `sep.plugins.card-qr.api-secret` (env `CARD_QR_PLUGIN_API_SECRET`)
  - plug-in: `sep.psp.api-secret` (env `PSP_API_SECRET`)
  - lokalno oba: `dev-psp-plugin-secret-change-me`
- za `GET` (sekcija 4): `canonical = "GET\n" + PATH + "\n" + ts + "\n" + hex(SHA-256(""))`
  (prazno telo, hex = `e3b0c442...b855`)

Test vektor (samo za proveru algoritma, vreme je staro):
- ključ `dev-psp-plugin-secret-change-me`, PATH `/api/v1/attempts`, `X-Timestamp: 1796472000`
- telo (tačno ovako, bez razmaka):
  `{"attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","method":"IPS_QR","amount":350.00,"currency":"RSD","bankMerchantId":"PARKING-001"}`
- `hex(SHA-256(telo))` = `8c269f98c77ecf424a46c3a74ad7d48ce34f4ea3c6d9d48c86f5344f30f00df0`
- `X-Signature` = `2//tGZ5vE4VDlngMNiitlB8Dhdh5Z0oao8nGkFQYIbg=`

Kasnije (KO, PCI DSS): mTLS između PSP-a i plug-ina (`plugin.mtls_cert_fingerprint` već
postoji u šemi). HMAC ostaje.

## 3. Plug-in → PSP: rezultat preko Kafke

- tema: `psp.attempt-results` (već u konfiguraciji oba servisa)
- **ključ poruke: `attemptId`** (String). Sve poruke jednog pokušaja idu u istu particiju, pa
  redosled za jedan pokušaj važi.
- vrednost: JSON kao **String** (`StringSerializer` / `StringDeserializer`), bez Spring
  `__TypeId__` zaglavlja. Klase su u dva servisa različite, pa PSP sam parsira JSON u svoj DTO.
- Kafka zaglavlja: `eventId` (UUID, isti kao u JSON-u) i `eventType` = `AttemptResult` (UTF-8 tekst).
  PSP ne mora da ih čita; korisna su za log i filtriranje.
- producer: `acks=all`, `enable.idempotence=true`; plug-in šalje preko outbox tabele (upis
  rezultata i poruke u istoj transakciji), pa poruka ne može da se izgubi ako plug-in padne
  posle commit-a.

```json
{
  "eventId": "0b8e7c52-2a8f-4b9d-9a51-6c0f2b1d7e44",
  "attemptId": "5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c",
  "method": "IPS_QR",
  "status": "SUCCEEDED",
  "amount": 350.00,
  "currency": "RSD",
  "stan": 17,
  "pspTimestamp": "2026-12-05T12:00:00.123Z",
  "globalTransactionId": "9c1d4e7f-...",
  "acquirerTimestamp": "2026-12-05T12:03:41.512Z",
  "occurredAt": "2026-12-05T12:03:42.007Z"
}
```

| polje | značenje |
| --- | --- |
| eventId | UUID poruke; isti ako se ista poruka pošalje ponovo |
| status | `SUCCEEDED`, `FAILED`, `EXPIRED` ili `ERROR` (samo konačni statusi) |
| amount, currency | iz zahteva (originalna valuta), radi provere na strani PSP-a |
| stan, pspTimestamp | STAN i vreme koje je plug-in poslao banci (spec tabela 1) |
| globalTransactionId, acquirerTimestamp | od banke (spec tabela 2); `null` za `EXPIRED`/`ERROR` |
| occurredAt | kad je plug-in saznao rezultat |

Pravila:
- **Jedan konačan status po pokušaju.** Plug-in menja stanje samo iz nekonačnog (uslovni
  `UPDATE`), pa callback i reconciler ne mogu da daju dva različita rezultata.
- Isporuka je **bar jednom** (at-least-once): ista poruka može stići dva puta. PSP prelazi u
  konačno stanje samo ako pokušaj još nije konačan (npr. `UPDATE payment_attempt SET status = ?
  WHERE id = ? AND status = 'PENDING'`), a ponovljenu poruku samo potvrdi (ack).
- PSP potvrđuje offset (`ack-mode: manual`, već podešeno) **posle** commit-a svoje transakcije.
- `ERROR` znači da plug-in nije uspeo da sazna ishod (banka nedostupna duže od roka). PSP ga
  tretira kao neuspeh za kupca, a novac nije skinut bez `SUCCEEDED`.

## 4. (rezerva) PSP → plug-in: stanje pokušaja

`GET /api/v1/attempts/{attemptId}` sa HMAC zaglavljima (sekcija 2).
Odgovor `200`: isti oblik kao Kafka poruka, ali bez `eventId` i `occurredAt`; `status` može biti i
`PENDING` (ishod još nije poznat, uključujući slučaj kad banka trenutno ne odgovara); nepoznat → `404`.
Služi za checkout stranicu posle povratka sa kartice i za ručno testiranje bez Kafke.

### 4.1 Registar plug-inova: `GET /capabilities`

Ugovor iz psp-core (`PluginCapabilitiesClient`, tara): PSP zove `GET {baseUrl}/capabilities` **bez
potpisa** pri registraciji plug-ina. Plug-in odgovara (od 6. 12.):
```json
{"methods":["CARD","IPS_QR"],"currencies":["RSD","EUR","USD"],"version":"0.1.0"}
```
U `psp_db` je plug-in već upisan seed-om (`V2__seed_payment_methods.sql`: `card-qr`,
`http://localhost:8083`, iste metode i valute), pa registracija preko API-ja lokalno nije potrebna.
Valute: za QR banka preračunava EUR/USD u RSD; za karticu račun kartice mora biti u valuti plaćanja
(demo kartice su RSD).

## 5. Šta treba da se potvrdi (pitanja za Vasilija)

1. HMAC iz sekcije 2 i poseban ključ PSP ↔ plug-in — ok?
2. Rezultat preko Kafke (sekcija 3) — tvoj PSP čita `psp.attempt-results`? Ako ti je lakše HTTP,
   javi pre nego što krenem korak 5.
3. `returnUrl` za karticu: koja adresa checkout-a (primer iz 1.1 je samo predlog)?
4. Da li `attemptId` već imaš kao UUID u `payment_attempt`?

## 6. Šta plug-in ima kad (moj plan)

| korak | šta radi | od tada Vasilije može |
| --- | --- | --- |
| 2 | potpis ka banci | — |
| 3 | `POST /api/v1/attempts` + GET | checkout prikazuje QR i šalje na karticu |
| 4–5 | callback banke + Kafka poruka | PSP dobija rezultat, webhook parkingu |
| 6 | reconciler | rezultat stiže i kad callback izostane |
| 7–8 | plaćanje karticom u banci | ceo tok za karticu |
| 9 | `/capabilities`, demo skript `demo/psp-sim.ps1`, uputstvo [`demo-e2e.md`](demo-e2e.md) | proba bez svog PSP-a, pa isto sa svojim |

**Stanje 6. 12.: koraci 2–9 su gotovi** na `feature/card-payment` (plug-in 64 testa, banka 87).

Do koraka 3 PSP može da radi sa lažnim plug-inom koji vraća odgovor iz 1.2, a rezultat može da
se pošalje ručno u Kafku:
```
docker exec -it sep-psp-dev-kafka-1 /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 \
  --topic psp.attempt-results --property parse.key=true --property key.separator='|'
5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c|{"eventId":"...","attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","status":"SUCCEEDED",...}
```
