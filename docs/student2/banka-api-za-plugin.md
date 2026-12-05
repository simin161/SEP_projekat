# Banka (Student 4) → kontekst za plugin i karticu (Student 2)

Ovaj fajl je za AI asistenta Studenta 2 (Maksim). Opisuje sve što banka nudi plugin-u `card-qr-plugin` i kartičnom delu u banci. Stanje: master posle commit-a „Bank: FX conversion to RSD for IPS QR forms” (4.12.2026). Sve ovde je implementirano i ručno testirano (Postman + mobilna banka).

## 1. Osnovno

| | |
|---|---|
| Banka | `backend/bank/bank-service`, paket `rs.sep.bank`, port **8086**, profil `local` |
| Baza banke | Postgres u Dockeru, `localhost:5435`, `bank_db`, `bank_user` / `bank_dev` |
| Plugin | `backend/psp/plugins/card-qr-plugin`, port **8083** |
| Demo prodavac u banci | `merchantId = "PARKING-001"` (V2 seed, aktivan, auth_type HMAC) |
| HMAC ključ (lokalno) | `dev-bank-psp-secret-change-me` (banka: `sep.psp.hmac-secret` u `application-local.yml`; plugin: `sep.bank.api-secret`) |
| Callback adresa (banka zove) | `sep.psp.callback-url` (lokalno `http://localhost:8083`) + `/api/v1/bank/callbacks` |
| Vreme | sve u UTC, `Instant`, ISO-8601 (`2026-12-04T18:30:00Z`) |

Banka ima **tri** tačke dodira sa plugin-om:
1. **Plugin → banka**: `POST /api/psp/payment-forms`, napravi formu (korak 3)
2. **Banka → plugin**: `POST {callback-url}/api/v1/bank/callbacks`, rezultat plaćanja (korak 6)
3. **Plugin → banka**: `POST /api/psp/payment-forms/status`, provera statusa kad callback ne stigne (reconciler)

## 2. HMAC potpis (plugin → banka, za oba endpointa 1 i 3)

Zaglavlja:
- `X-Timestamp`: Unix vreme u **sekundama**, kao string (npr. `"1764870000"`)
- `X-Signature`: Base64( HMAC-SHA256( ključ, canonical ) )
- `Content-Type: application/json`

```
canonical = "POST" + "\n" + PATH + "\n" + X-Timestamp + "\n" + hex( SHA-256( telo zahteva, UTF-8 ) )
```
- `PATH` je tačna putanja bez hosta: `/api/psp/payment-forms` ili `/api/psp/payment-forms/status`
- hex je mala slova (64 znaka)
- banka prihvata vreme ±5 minuta (300 s), poredi potpis u konstantnom vremenu, i za **svaku** grešku vraća isto: `401` `"Invalid signature"`
- nema nonce-a: ponovljen zahtev je bezopasan, jer je pravljenje forme idempotentno (vidi 3.3)

**VAŽNO:** potpisuje se **tačan tekst tela koji se šalje**. Ne koristiti `RestClient.body(objekat)`, jer onda Jackson serijalizuje posle potpisivanja i bajtovi mogu da se razlikuju. Prvo serijalizuj u String, potpiši taj String, pošalji taj String:

```java
String json = jsonMapper.writeValueAsString(request);   // tools.jackson.databind.json.JsonMapper
String ts = String.valueOf(clock.instant().getEpochSecond());
String bodyHash = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
String canonical = "POST\n" + path + "\n" + ts + "\n" + bodyHash;
Mac mac = Mac.getInstance("HmacSHA256");
mac.init(new SecretKeySpec(apiSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
String signature = Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));

restClient.post().uri(path)
        .contentType(MediaType.APPLICATION_JSON)
        .header("X-Timestamp", ts)
        .header("X-Signature", signature)
        .body(json)                       // String, ne objekat
        .retrieve()
        .body(BankCreateFormResponse.class);
```

Verifikacija u banci: `rs.sep.bank.form.PspSignatureVerifier`.

### Test vektori (ključ `dev-bank-psp-secret-change-me`, X-Timestamp `1764870000`)
Za unit test potpisivanja u plugin-u (telo je tačno ovaj string, bez razmaka):

1. PATH `/api/psp/payment-forms`
   - telo: `{"merchantId":"PARKING-001","amount":10,"currency":"EUR","stan":42,"pspTimestamp":"2026-12-04T18:30:00Z","method":"IPS_QR"}`
   - hex SHA-256 tela: `d259b5832bb96496e9d3a9419a70ee8831abd47a0860098aa607580d4344333a`
   - X-Signature: `huYC99Ry7DULhqrXFj2xBfxpq85rVS9tr0jS1h9supE=`
2. PATH `/api/psp/payment-forms/status`
   - telo: `{"merchantId":"PARKING-001","stan":42,"pspTimestamp":"2026-12-04T18:30:00Z"}`
   - hex SHA-256 tela: `9c9a48dfa10e2feacbebcfea22aed143e3097bf199f9aaeacc6107767a343077`
   - X-Signature: `D3VRlaJe2SA8jxUZmd9Fihx5q61Ao8io+4siamnRfzo=`

(Pravi zahtev sa ovim vremenom banka odbija jer je stariji od 5 min. Vektori su samo za proveru algoritma.)

## 3. Plugin → banka: napravi formu (korak 3)

`POST http://localhost:8086/api/psp/payment-forms` (+ HMAC zaglavlja)

### 3.1 Zahtev
```json
{
  "merchantId": "PARKING-001",
  "amount": 10.00,
  "currency": "EUR",
  "stan": 42,
  "pspTimestamp": "2026-12-04T18:30:00Z",
  "method": "IPS_QR",
  "returnUrl": "http://localhost:8082/checkout/..."
}
```
| polje | pravilo |
|---|---|
| merchantId | obavezno; mora da postoji u `bank_merchant` i da je `active` |
| amount | obavezno, > 0 |
| currency | obavezno, 3 slova (`RSD`, `EUR`, `USD`...) |
| stan | obavezno, long (ID pokušaja kod PSP-a/plugin-a) |
| pspTimestamp | obavezno, Instant |
| method | `CARD` ili `IPS_QR` |
| returnUrl | opciono, max 2048. Za `CARD`: kuda stranica banke vraća browser kupca posle plaćanja. Za QR se ne koristi |

Napomena: `BankCreateFormRequest` u plugin-u trenutno nema `returnUrl`. Dodati ga ako kartica treba povratak na checkout.

### 3.2 Odgovor 201
```json
{
  "paymentId": "100007",
  "method": "IPS_QR",
  "expiresAt": "2026-12-04T18:45:00Z",
  "qrText": "K:PR|V:01|C:1|R:...|N:PARKING SERVIS DOO|I:RSD1176,48|SF:221|S:Parkiranje|RO:00100007",
  "qrImage": "iVBORw0KGgo...",
  "paymentUrl": null
}
```
- `IPS_QR`: popunjeni `qrText` (NBS IPS tekst) i `qrImage` (PNG 300×300, Base64, **bez** prefiksa `data:image/png;base64,`); `paymentUrl` je null
- `CARD`: popunjen `paymentUrl` (potpisan link na stranicu banke `/pay/card/{paymentId}`, gradi ga `CardFormHandler`); `qrText` i `qrImage` su null
- `paymentId` = ID forme u banci, iz sekvence `payment_id_seq` (od 100000)
- forma važi **15 minuta** (`expiresAt`)
- `stan` i `pspTimestamp` se ne vraćaju, plugin ih već ima

Ovo se lepo mapira na `InitiateAttemptResponse`: `IPS_QR` → `SHOW_QR` (qrText, qrImage, expiresAt); `CARD` → `REDIRECT` (redirectUrl = paymentUrl).

### 3.3 Idempotentnost
Ako stigne zahtev sa **istim** `merchantId + stan + pspTimestamp`, banka **ne pravi novu formu**, nego vraća postojeću (201, isti `paymentId` i QR), čak i ako su ostala polja drugačija. Plugin zato sme bezbedno da ponovi zahtev posle timeout-a. U bazi je i `UNIQUE (merchant_id, stan, psp_timestamp)`.

**Pazi na preciznost vremena:** Postgres čuva mikrosekunde. Ako plugin koristi `Instant.now()`, odseci na mikro (ili mili) sekunde **pre** slanja i pre čuvanja kod sebe (`truncatedTo(ChronoUnit.MILLIS)`). Isti `pspTimestamp` mora da se pošalje i u status zahtevu, inače banka vraća 404.

### 3.4 Konverzija u RSD (FX), samo za `IPS_QR`
NBS IPS podržava samo dinare. Ako je `method = IPS_QR` i `currency != RSD`:
- banka uzme današnji **srednji kurs NBS** (`https://kurs.resenje.org/api/v1/currencies/{cur}/rates/today`, polje `exchange_middle`)
- `amount_RSD = amount × kurs`, zaokruženo na 2 decimale (HALF_UP)
- forma, QR, provera i skidanje sa računa idu u **RSD**; u formi se čuvaju i `original_amount`, `original_currency`, `fx_rate` (zaključan kurs)
- dinarski iznos se vidi u `qrText` (`I:RSD1176,48`); posebno polje u odgovoru ne postoji

**Plugin i PSP NE treba da konvertuju**, šalju iznos u originalnoj valuti, a banka sve radi sama. Za `CARD` banka **ne** konvertuje.

Ako kursni API ne radi ili valuta ne postoji → `400` `"Exchange rate unavailable for XYZ"`.

### 3.5 Greške
| kod | detail | kada |
|---|---|---|
| 401 | `Invalid signature` | nema/loš potpis, vreme van ±5 min |
| 400 | `Invalid request body` | telo nije ispravan JSON |
| 400 | `Invalid request fields` | validacija polja |
| 400 | `Unknown or inactive merchant` | prodavac ne postoji ili nije aktivan |
| 400 | `Exchange rate unavailable for ...` | FX nije uspeo |

Format je Spring `ProblemDetail`: `{"type","title","status","detail","instance"}`.

## 4. Banka → plugin: callback (korak 6)

Banka šalje **posle commit-a** transakcije (`@TransactionalEventListener(AFTER_COMMIT)` + `@Async`, klasa `rs.sep.bank.callback.BankCallbackSender`):

`POST {sep.psp.callback-url}/api/v1/bank/callbacks`, `Content-Type: application/json`
```json
{
  "paymentId": "100007",
  "merchantId": "PARKING-001",
  "stan": 42,
  "pspTimestamp": "2026-12-04T18:30:00Z",
  "status": "SUCCEEDED",
  "globalTransactionId": "07222af3-24f7-4e74-b51a-44de9670463d",
  "acquirerTimestamp": "2026-12-04T18:32:11.123456Z"
}
```
- isti oblik kao `BankPaymentResult` u plugin-u
- `status`: samo `SUCCEEDED` ili `FAILED`
- `FAILED`: `globalTransactionId` i `acquirerTimestamp` su `null` (npr. nema dovoljno sredstava)
- plugin treba da odgovori **2xx**; banka **ne ponavlja** slanje. Neuspeh samo upiše u log (`Callback failed`), a za to postoji provera statusa (sekcija 5)
- plugin treba da bude **idempotentan** na callback (isti `paymentId`/`stan` može stići i preko callback-a i preko statusa). `CallbackInbox` tabela je dobro mesto za to
- callback trenutno **nije potpisan** HMAC-om. Ako plugin hoće da bude siguran, posle callback-a može da potvrdi rezultat pozivom statusa (sekcija 5)
- jedan pokušaj po formi (spec 4.d): posle prvog pokušaja (uspeh ili neuspeh) forma je `USED`. Novi pokušaj = **nova forma** (novi STAN)

## 5. Plugin → banka: provera statusa (reconciler)

`POST http://localhost:8086/api/psp/payment-forms/status` (+ HMAC zaglavlja, PATH `/api/psp/payment-forms/status`)

Zahtev (isti `merchantId + stan + pspTimestamp` kao pri pravljenju forme):
```json
{
  "merchantId": "PARKING-001",
  "stan": 42,
  "pspTimestamp": "2026-12-04T18:30:00Z"
}
```

Odgovor 200, **isti oblik kao callback** (`BankPaymentResult`):

| status | značenje | šta plugin radi |
|---|---|---|
| `SUCCEEDED` | plaćeno; ima `globalTransactionId` i `acquirerTimestamp` | zatvori kao uspešno |
| `FAILED` | pokušaj nije uspeo | zatvori kao neuspešno |
| `PENDING` | nema transakcije, forma još važi | pitaj ponovo kasnije |
| `EXPIRED` | nema transakcije, rok prošao | zatvori kao neuspešno/isteklo |

`PENDING` i `EXPIRED` dolaze **samo** preko statusa, callback ih ne šalje.

Greške: `404` `Payment not found` (nema prodavca ili forme sa tim podacima), `401`, `400` kao gore.

Implementacija: `PaymentFormController.status` → `PaymentFormService.status/toStatus` (status iz najnovije `bank_transaction` za formu, inače PENDING/EXPIRED po `expires_at`).

Za `RestBankClient.status(...)`: isti obrazac kao `createForm`, samo druga putanja i telo `{merchantId, stan, pspTimestamp}`; odgovor je `BankPaymentResult`.

## 6. Istek forme

`rs.sep.bank.form.PaymentFormExpiryJob`: svakih 60 s (`@Scheduled(fixedDelay = 60000)`) prebaci sve `NEW` forme kojima je prošao `expires_at` u `EXPIRED`. Callback se ne šalje, plugin to vidi preko statusa (`EXPIRED`).

## 7. Kartica u banci (CardPaymentService), kako se kači na zajednički korak 5

Zajednički kod za karticu i QR je `rs.sep.bank.service.PaymentProcessingService`:

```java
// 1) provera forme: metod, status NEW, nije istekla -> PaymentException
paymentProcessingService.checkForm(form, PaymentMethod.CARD);

// 2) ... tvoja provera kartice (PAN, CVV, rok, vlasnik, status ACTIVE) ...

// 3) rezervacija + transakcija + callback (sve u jednoj transakciji)
return paymentProcessingService.complete(form, card.getAccount(), card);
```
- `complete(form, account, card)`: atomski `reserve` (UPDATE ... WHERE available >= iznos). Ako nema para → sam poziva `fail(...)` i vraća FAILED. Inače `markUsed`, SUCCEEDED transakcija sa `globalTransactionId` (UUID) i `acquirerTimestamp`, objava callback-a posle commit-a. Vraća `PaymentResultDTO(paymentId, transactionId, status, amount, currency, message)`
- `fail(form, account, card, reason)`: forma `USED` + FAILED transakcija sa `failure_reason` + callback FAILED. Koristi ga i za odbijenu karticu (pogrešan CVV, istekla, blokirana), tako da i taj pokušaj troši formu (spec 4.d)
- oba su `@Transactional`; pozivaj ih iz svoje servisne metode (druga klasa → proxy radi; ako je i tvoja metoda `@Transactional`, priključuju se njenoj transakciji)
- `PaymentException` (RuntimeException) → rollback cele transakcije
- zaštita od dvostrukog plaćanja: `checkForm` (NEW) + `markUsed` (UPDATE ... WHERE status = NEW AND expires_at > now) + jedinstveni indeks `uq_bank_transaction_one_reservation` (jedna SUCCEEDED po formi)
- valuta: CARD forme se **ne** konvertuju, pa `account` mora biti u valuti forme (ili to rešiš u kartičnom delu)

## 8. Flyway u banci
- Student 4: V4–V9 (iskorišćeno V4, V5, V6). Student 2: od V10.
- `application-local.yml` ima `spring.flyway.out-of-order: true`, jer niže verzije mogu stići posle viših.
- Stare migracije se nikad ne menjaju. `ddl-auto: validate`: polje u entitetu bez kolone = banka ne kreće.

## 9. Brzi test iz Postman-a (pre-request skripta)
```javascript
const secret = "dev-bank-psp-secret-change-me";
const path = "/api/psp/payment-forms";            // ili "/api/psp/payment-forms/status"
const timestamp = Math.floor(Date.now() / 1000).toString();
const body = pm.request.body.raw;
const bodyHash = CryptoJS.SHA256(body).toString(CryptoJS.enc.Hex);
const canonical = "POST\n" + path + "\n" + timestamp + "\n" + bodyHash;
const signature = CryptoJS.HmacSHA256(canonical, secret).toString(CryptoJS.enc.Base64);
pm.request.headers.upsert({ key: "X-Timestamp", value: timestamp });
pm.request.headers.upsert({ key: "X-Signature", value: signature });
```
QR iz odgovora se vidi u browseru: `data:image/png;base64,` + ceo `qrImage`.

## 10. Šta je na plugin-u (dogovor u timu)
- `POST /api/v1/attempts` (PSP → plugin): napravi pokušaj, pozovi banku (sekcija 3), vrati `InitiateAttemptResponse`
- HMAC potpis u `RestBankClient` (sekcija 2) + `status(...)` (sekcija 5)
- `POST /api/v1/bank/callbacks` (sekcija 4) → ažuriraj pokušaj → javi rezultat PSP-u
- reconciler: periodično za pokušaje bez konačnog rezultata zovi status
- `CardPaymentService.pay()` u banci (sekcija 7)

Pitanja za Studenta 4 (Vasilije): oblik odgovora, nova polja, HMAC, sve što fali u banci.
