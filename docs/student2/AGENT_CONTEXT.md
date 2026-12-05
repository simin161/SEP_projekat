# Kontekst za AI asistenta — Student 2 (SEP 2026/27)

> Ovaj fajl je za AI agenta u IDE-u. Na početku sesije: „Pročitaj `docs/student2/AGENT_CONTEXT.md` i drži se pravila iz sekcije 1.“
> Stanje: 3. decembar 2026, grana `feature/card-payment`. Grana sadrži i `feature/psp-dashboard` (student 1), koji **još nije u `master`-u**.

---

## 1. Tvoja uloga (obavezno pročitaj)

**Promena od 5. decembra 2026:** zbog roka (nedelja 6.12. oko 17h) **ti pišeš kod (uglavnom), a ja
ga detaljno čitam**. Cilj mi je i dalje da duboko razumem **Kafku** i **obradu plaćanja
(FinTech)**, pa je objašnjenje deo svakog koraka. Plan i stanje: [`PLAN.md`](PLAN.md).

**Kako radimo:**
- **mali koraci**: jedan korak = jedna celina (npr. samo HMAC potpis, samo jedan endpoint), pa
  stani i javi;
- posle svakog koraka **obično objašnjenje** šta je urađeno i zašto, jednostavnim rečima;
- **detaljno objašnjenje** za mesta vezana za plaćanja i FinTech (idempotencija, STAN i
  vreme, stanja plaćanja, HMAC, rezervacija, reconcile), za rad sa bazom (`@Transactional`,
  granice transakcije, uslovni `UPDATE`, jedinstveni ključevi, zaključavanje) i za **Kafku**
  (ključ poruke, producer, outbox, ponavljanje, idempotentan consumer): šta se dešava korak po
  korak, šta može da pođe naopako i kako ga kod sprečava;
- uz testove koje sam pokrećeš, napiši mi **kako da ručno testiram** (komande, Postman/curl,
  šta treba da vidim u bazi i u logu);
- delovi označeni sa 🎓 u starom planu (sekcija 5) više nisu zabranjeni: pišeš ih ti, ali sa
  detaljnim objašnjenjem.

**I dalje važi:**
- ne menjaj tuđe delove (vidi sekciju 3) bez dogovora — predloži poruku za kolegu;
- **nikad** ne dodaj `Co-Authored-By` ni bilo kakav potpis AI-ja u commit-ove i PR-ove;
- ne loguj i ne čuvaj PAN ni CVV, ni u primerima.

Commit-ovi: mali (jedna celina po commit-u), stil `add: ...` / `fix: ...` / `test: ...`, malim slovima, engleski.

**Spajanje:** stariji deo `feature/psp-dashboard` je od tada spojen u `master` (do `01e7e20`), pa ta
zabrana više ne važi. Tarini noviji commit-ovi (klijentski portal, audit pretraga) su još samo na
njenoj grani — njih ne spajati u `master` umesto nje.
Nova podela posla i redosled su u [`PLAN.md`](PLAN.md); ugovor sa bankom u
[`banka-api-za-plugin.md`](banka-api-za-plugin.md).

---

## 2. Projekat ukratko

Fakultetski projekat „Sistemi elektronskog plaćanja“. Specifikacija: `SEP - Specifikacija 2026_2027.pdf` (koren repozitorijuma). Dizajn: `SEP_dizajn_sistema.drawio`, `SEP_model_podataka.drawio`, `SEP_dijagrami_sekvenci.drawio` (strana 1 = plaćanje karticom, strana 2 = produženje i istek — to su moje specifikacije za implementaciju).

Tri nezavisna Maven projekta (Spring Boot 4.1, Java 25, PostgreSQL, Flyway, Lombok):

| Projekat | Servisi (port) | Infrastruktura |
|---|---|---|
| `backend/parking-system` | `parking-service` (8081) | Postgres 5433, Mailpit 1025/8025 |
| `backend/psp` | `psp-core` (8082), `card-qr-plugin` (8083), `paypal-plugin` (8084), `crypto-plugin` (8085, Kotlin) | Postgres 5434, Kafka 9092, Redis 6379 |
| `backend/bank` | `bank-service` (8086) | Postgres 5435 |

Pokretanje: u svakom projektu `docker compose up -d`, pa servis sa profilom `local`. Redosled: bank → psp → parking.

**Build napomene:**
- Projekat traži **JDK 25** (u IntelliJ-u: Project SDK = 25).
- Ako Maven puca sa `401 Unauthorized` od `gitlab.itsluzba.ftn.uns.ac.rs`, to je fakultetski repo iz `~/.m2/settings.xml`. Zaobilaženje: build sa praznim settings fajlom (`mvn -s prazan-settings.xml ...`, gde je sadržaj `<settings/>`).

**Tok plaćanja karticom** (spec. str. 5–6, sekvenca 1):
1. Parking pravi nalog i šalje PSP-u `POST /api/v1/payments` (HMAC, Idempotency-Key) → `{paymentId, checkoutUrl}`.
2. Kupac na PSP checkout-u bira KARTICA → PSP pravi `payment_attempt` → poziva `card-qr-plugin` → plug-in generiše STAN + PSP_TIMESTAMP i traži od banke formu.
3. Banka (`POST /api/psp/payment-forms`) pravi `payment_form` (TTL 15 min) i vraća `PAYMENT_ID` + `PAYMENT_URL`.
4. Kupac na stranici banke unosi PAN, MM/YY, CVV, ime → Luhn, datum, jedan pokušaj, iznos se ne menja.
5. Banka atomski rezerviše sredstva → `GLOBAL_TRANSACTION_ID`, `ACQUIRER_TIMESTAMP`.
6. Banka šalje callback plug-inu → plug-in objavljuje `AttemptResult` na Kafka temu `psp.attempt-results` → PSP core (idempotentni consumer) menja stanje + outbox → webhook parkingu → parking aktivira sesiju. Redirect pregledača **nije** dokaz uspeha; reconciler proverava status kad callback/webhook izostane.

---

## 3. Tim i dogovori

| Student | Ko | KT1 | KO |
|---|---|---|---|
| 1 | tara53cic | PSP dashboard | PayPal |
| **2** | **maksimprivalov (ja)** | **plaćanje karticom + validacija forme** | **produženje sesije + obaveštenja o isteku**, 1 scenario testa performansi |
| 3 | simin161 | parking sistem + aktivacija sesije | kripto |
| 4 | vasilije dojcinov | IPS QR, banka, mobilna banka | specijalni slučajevi |

Zajedno: PCI DSS (zahtevi 3, 4, 7, 8, 10), visoka dostupnost, skaliranje PSP-a.

**Dogovor sa Vasilijem (banka, `backend/bank/bank-service`):**
- moj kod je u paketu `rs.sep.bank.card`;
- Flyway: Vasilije V4–V9, ja **od V10** (lokalno je uključen `spring.flyway.out-of-order: true`);
- `SecurityConfig` je zajednički: samo dodajem svoje putanje;
- `PaymentProcessingService` (`checkForm`, `complete`) i entitete **samo koristim**; za izmene pišem Vasiliju;
- koraci 3 (pravljenje forme, Strategy sa `PaymentFormHandler`), 5 (rezervacija) i 6 (callback, status po STAN-u) su njegovi; moji su korak 2 (PSP → plug-in → banka) i korak 4 za karticu.

**Ugovor banka ↔ plug-in:**
- Korak 3: `POST {bank}/api/psp/payment-forms`
  `{"merchantId":"PARKING-001","amount":350.00,"currency":"RSD","stan":1,"pspTimestamp":"2026-12-02T18:00:00Z","method":"CARD"}`
  → 201 `{paymentId, method, expiresAt, qrText, qrImage, paymentUrl}` (za CARD su `qrText`/`qrImage` null). Isti `merchantId+stan+pspTimestamp` vraća istu formu. HMAC zaglavlja: Vasilije javlja.
- Korak 6 (callback banke): `POST http://localhost:8083/api/v1/bank/callbacks`
  `{paymentId, merchantId, stan, pspTimestamp, status: SUCCEEDED|FAILED, globalTransactionId, acquirerTimestamp}`.
- Status kad callback izostane: po `merchantId + stan + pspTimestamp`, isti oblik kao callback (endpoint javlja Vasilije).

**Otvorena pitanja poslata Vasiliju:**
1. Spec. 4.d traži **jedan pokušaj po formi**, a `complete()` kod nedovoljno sredstava ostavlja formu `NEW`. Tražen je `fail(form, account, card, reason)` (FAILED transakcija + forma USED + callback), koji zovem i kad odbijem karticu.
2. `returnUrl` u zahtevu za formu, da banka posle plaćanja vrati kupca na PSP `/checkout/return`.

**Otvoreno sa ostalima:**
- ko pravi univerzalni tok u `psp-core` (`POST /api/v1/payments`, checkout, Kafka consumer, outbox → webhook). Ako niko — ja;
- sa simin161: ugovor webhook-a (`payment.succeeded/failed/expired`, `refund.succeeded`, HMAC + `eventId`);
- sa tarom: kada spaja `feature/psp-dashboard` u `master`; ko pravi **aktivaciju metode za klijenta** (`merchant_method.active` je podrazumevano `false`, a endpoint za uključivanje ne postoji — bez toga checkout nema šta da ponudi); klijentski portal (`/api/merchant/**`) i pravilo „uvek bar jedna aktivna metoda“.

---

## 4. Šta je već urađeno (grana `feature/card-payment`)

**Banka (`rs.sep.bank.card`):**
- `CardFormHandler` — za CARD vraća `paymentUrl = {sep.card.public-url}/pay/card/{id}?t=<token>`.
- `PaymentLinkSigner` — token = Base64url(HMAC-SHA256(`sep.card.link-secret`, paymentId)); ne čuva se (payment_id je redni broj, pa bez tokena svako može da otvori tuđu formu).
- `CardPageController` + šabloni `templates/card/*.html` — GET/POST `/pay/card/{id}`; bez tokena 404; iznos samo iz baze; loš oblik polja (`@Pattern` u `CardPaymentRequest`) ponovo prikaže formu i **ne troši** pokušaj.
- `CardFormViewService`, `CardFormView` — šta stranica prikazuje (PAYABLE/USED/EXPIRED).
- `CardRepository` — `findByPanHash` (učitava i račun), `existsByPanHash`.
- `CardProperties` (`sep.card.*`): `public-url`, `link-secret`, `keys.pan-encryption|pan-hash|cvv` (Base64, 32 bajta), `demo-cards`. Lokalne vrednosti su u `application-local.yml`.
- `DemoCardSeeder` (samo kad `sep.card.demo-cards=true`) — 4 test kartice (marko 4111…1111 12/29, petar 5555…4444 06/28, istekla 4012…1881 01/25, blokirana 5105…5100), u log ispisuje CVV i linkove za demo forme. Dok `CardCrypto` ne radi, preskače kartice.
- `V10__seed_demo_card_forms.sql` — CARD forme 2001 (350 RSD), 2002 (1200 RSD, petar nema dovoljno), 2003 (istekla).
- **Stubovi za mene:** `CardCrypto`, `CardPaymentService.pay()` (TODO u komentarima).
- Testovi: `PaymentLinkSignerTest`, `CardFormHandlerTest`, `CardPageControllerTest` (61 test u banci, svi zeleni).

**Plug-in (`backend/psp/plugins/card-qr-plugin`):**
- `V1__card_schema.sql`: `card_payment` (PK `attempt_id`, UNIQUE `bank_merchant_id+stan+psp_timestamp`), `callback_inbox` (UNIQUE `attempt_id+status`), sekvenca `stan_seq`.
- Entiteti `CardPayment`, `CallbackInbox`, enumi `CardPaymentStatus` (INITIATED, PENDING, SUCCEEDED, FAILED, EXPIRED, ERROR), `PaymentMethod`.
- Repozitorijumi (`findByBankMerchantIdAndStanAndPspTimestamp`, `nextStan()`, `existsByAttemptIdAndStatus`).
- DTO: `InitiateAttemptRequest` (attemptId, method, amount, currency, **bankMerchantId** — stiže od PSP-a iz `merchant_method.provider_merchant_id`), `InitiateAttemptResponse` (REDIRECT / SHOW_QR).
- `BankClient` + `RestBankClient` (`createForm` bez HMAC-a; `status` baca jer endpoint još ne postoji).
- Nema kontrolera, servisa ni Kafke — to radim ja. `SecurityConfig` plug-ina je još sve `denyAll`.

**PSP core — dashboard (student 1, grana `feature/psp-dashboard`, spojena u moju granu):**

Gotovo (samo backend, REST; nema UI-ja):
- šema `V1__dashboard_schema.sql` (`merchant`, `psp_user`, `password_history`, `plugin`, `payment_method`, `merchant_method`, `audit_log` — samo INSERT), seed `V2` (plug-inovi `card-qr`/`paypal`/`crypto` i metode `CARD`, `IPS_QR`, `PAYPAL`, `CRYPTO`);
- `/api/auth/*`: login (sesije u Redis-u, zaključavanje posle neuspelih pokušaja), obavezna promena lozinke (politika + istorija), TOTP MFA (setup, confirm, login sa zaštitom od replay-a), logout, `/me`; super admin se pravi iz `sep.security.super-admin.*`;
- `/api/admin/merchants` (samo SUPER_ADMIN): registracija klijenta → vraća `merchantId`, **`apiSecret`** (čuva se šifrovan u `api_secret_enc`, `EncryptionService` AES-GCM), email admina i privremenu lozinku; lista, detalj, `PATCH /{id}/status` (ACTIVE/SUSPENDED); `GET /{id}/methods`; `PUT /{id}/methods/{code}/provider` → **`provider_merchant_id`** (MERCHANT_ID kod banke, npr. `PARKING-001` za CARD);
- `/api/admin/payment-methods`: lista metoda;
- `AuditService` (PCI DSS 10), `ClientIpResolver`, `TokenGenerator`, `PasswordPolicy`, `TotpService`, testovi; primeri poziva u `src/test/resources/http/*.http`.

Nedostaje (tarin deo, bitno za mene):
- uključivanje/isključivanje metode za klijenta (`merchant_method.active`), klijentski portal `/api/merchant/**` (nema kontrolera), pravilo „bar jedna aktivna metoda“;
- registracija plug-ina bez restarta (tema `psp.registry-events` je samo u konfiguraciji);
- UI dashboard-a.

Šta koristim iz toga u fazi C: `Merchant` (`merchantId`, `apiSecretEnc`, `webhookUrl`, `success/failed/errorUrl`, `rateLimitPerMin`, `status`), `MerchantMethod` (`active`, `providerMerchantId` → `InitiateAttemptRequest.bankMerchantId`), `Plugin.baseUrl` (adresa plug-ina), `EncryptionService`, `AuditService`, `GlobalExceptionHandler` / `ApiException`. `SecurityConfig` je sesijski (`SessionAuthFilter`) i za `/api/v1/**` je `denyAll` — klijentski API traži poseban filter (HMAC), ne sesiju.

---

## 5. Plan po koracima

Oznake: 🎓 = pišem sam (ti mentorišeš), 🧰 = šablonski, možeš da napišeš kad tražim. Svaki korak se završava testovima i malim commit-om.

### Faza A — kartica u banci (KT1)

**A1 🎓 `CardCrypto`** (`rs.sep.bank.card.CardCrypto`)
- `encryptPan`/`decryptPan`: AES/GCM/NoPadding, nasumičan IV 12 B ispred šifrata (uzor: `backend/psp/psp-core/.../util/EncryptionService.java`).
- `panHash`: HMAC-SHA256 (deterministički, za pretragu).
- `cvv`: HMAC-SHA256(cvv ključ, PAN + MMYY + serviceCode) → 3 cifre.
- Gotovo kad: round-trip test, isti PAN → isti heš, različit ključ → različit heš; lokalno pokretanje ubaci 4 kartice i ispiše CVV-ove.
- Nauči: zašto GCM (autentifikovano šifrovanje), zašto heš ≠ šifrovanje, PCI DSS 3.3.1 (CVV se ne čuva) i 3.5 (PAN nečitljiv), rotacija ključeva.

**A2 🎓 `CardPaymentService.pay()`**
- forma po id → `checkForm(form, CARD)` → Luhn → MM/YY (mesec 1–12, nije istekla prema `Clock`) → kartica po `panHash` → ACTIVE, ime i datum se poklapaju → CVV upoređen sa `MessageDigest.isEqual` → `paymentProcessingService.complete(form, card.getAccount(), card)`.
- Metoda je `@Transactional`; `complete` se priključuje istoj transakciji.
- Gotovo kad: testovi za ispravnu karticu, pogrešan Luhn, istekla, blokirana, pogrešan CVV, nedovoljno sredstava (petar, forma 2002), dva paralelna plaćanja iste forme → jedna rezervacija.
- Nauči: atomska rezervacija (`UPDATE … WHERE available >= amount`) vs. „pročitaj-proveri-upiši“, uslovni UPDATE kao zaštita od duplog plaćanja, timing napadi.

**A3 🎓 neuspeh troši pokušaj + povratak na PSP** — kad Vasilije doda `fail(...)` i `returnUrl`: pozovi `fail` za odbijenu karticu; `result.html` → redirect na `returnUrl` (samo `paymentId`, bez statusa — PSP ne veruje redirect-u).

### Faza B — plug-in i Kafka (KT1) — glavni deo za učenje

**B1 🎓 `POST /api/v1/attempts`** (PSP core → plug-in)
- upis `CardPayment` INITIATED (STAN iz `nextStan()`, `pspTimestamp = now`) → `BankClient.createForm` → PENDING sa `bankPaymentId`, `paymentUrl`/`qrPayload`, `expiresAt` → odgovor REDIRECT ili SHOW_QR.
- Ako banka ne odgovori: ERROR, kasnije reconcile (isti STAN + timestamp = ista forma, zahtev je idempotentan).
- Ponovljen zahtev sa istim `attemptId` vraća isti odgovor.
- 🧰 HMAC potpis zahteva prema banci kad Vasilije javi zaglavlja; `SecurityConfig` plug-ina (otvoriti putanje uz proveru potpisa PSP-a).

**B2 🎓 `POST /api/v1/bank/callbacks`** (banka → plug-in)
- provera HMAC-a → nađi po `merchantId+stan+pspTimestamp` → `callback_inbox` (duplikat = 200 bez efekta) → uslovni prelaz PENDING → SUCCEEDED/FAILED → `AttemptResult` na Kafka temu `psp.attempt-results`.
- Ključ poruke = `attemptId` (ili `paymentId`) zbog redosleda u particiji; poruka nosi `eventId`.
- Pitanje za razmišljanje: šta ako commit u bazi uspe, a slanje na Kafku ne (ili obrnuto)? → **transactional outbox** (tabela + scheduler koji objavljuje) vs. Kafka transakcije.
- Konfiguracija producera već postoji: `acks: all`, `enable.idempotence: true`.

**B3 🎓 reconciler u plug-inu** — `@Scheduled`: PENDING/ERROR stariji od X → `BankClient.status(...)` → isti prelaz kao callback.

### Faza C — PSP core tok plaćanja (KT1, ako preuzmem)

Model: `SEP_model_podataka.drawio` strana 2 (`payment`, `payment_attempt`, `idempotency_key`, `outbox_event`, `processed_event`, `payment_event`, `payment_attempt_event`, `webhook_delivery`).
- C1 🧰 migracija `V3__payments.sql`, entiteti, repozitorijumi.
- C2 🎓 `POST /api/v1/payments`: HMAC klijenta (`merchant.api_secret_enc` + postojeći `EncryptionService`), Idempotency-Key (isti ključ + isto telo → isti odgovor; isti ključ + drugo telo → 422), `UNIQUE(merchant_id, merchant_order_id)`.
- C3 🧰 checkout stranica (lista aktivnih `merchant_method`; dok tara ne napravi uključivanje metode, za demo se `active` postavlja ručno u bazi ili seed-om), 🎓 izbor metode → `payment_attempt` → poziv plug-ina na `plugin.base_url` sa `bankMerchantId = provider_merchant_id`.
- C4 🎓 `@KafkaListener` na `psp.attempt-results` (grupa `psp-core-attempts`, manual ack): idempotentno preko `processed_event`, uslovni UPDATE + `payment_event` + `outbox_event` u **istoj** transakciji, ack tek posle commit-a.
- C5 🎓 outbox dispatcher → webhook parkingu (HMAC, `eventId`), retry sa eksponencijalnim backoff-om, `webhook_delivery`.
- C6 🎓 reconciler + isticanje plaćanja (`payment.expired`).
- C7 🧰 demo: klijent „parking“ preko postojećeg admin API-ja (`POST /api/admin/merchants`, pa `PUT /api/admin/merchants/{id}/methods/CARD/provider` sa `PARKING-001`; primeri u `admin-merchants.http`), `apiSecret` i `merchantId` u `sep.psp-client.*` parkinga → ceo tok end-to-end.

### Faza D — KO: produženje i obaveštenja (`parking-service`)

Specifikacija: sekvenca 2 u `SEP_dijagrami_sekvenci.drawio`. Šema već postoji (`extension`, `scheduled_notification`, `status_change`, `notify_before_min`).
- D1 🎓 `ZoneRuleValidator.validateExtension` (ACTIVE, `extensionsAllowed`, `maxExtensionCount`, `maxMinutesPerExtension`, ukupno ≤ `maxParkingMinutes`, korak) + `quoteExtension` (cena od **starog** `endAt`).
- D2 🎓 `POST /api/sessions/{id}/extensions`: nalog EXTENSION + `extension` PENDING u jednoj transakciji; paralelan zahtev → 409 (parcijalni unique indeks) — specijalni slučaj 6.
- D3 🎓 webhook za EXTENSION, pravila A–D: **važi trenutak inicijalizacije** (A: aktivna → `endAt += trajanje`; B: u grace periodu → `previousEndAt + trajanje`; C: neuspeh → REJECTED, plaćeno vreme ostaje; D: uspeh posle grace-a → REFUND_REQUIRED → refund). Svaki prelaz u `status_change` — specijalni slučaj 7.
- D4 🎓 `SessionExpiryJob` (`@EnableScheduling`, `SELECT … FOR UPDATE SKIP LOCKED`): ACTIVE → EXPIRED_PENDING_EXTENSION / EXPIRED; grace istekao → EXPIRED.
- D5 🎓 refund parking → PSP → plug-in → banka (REFUND u banci ide preko Vasilija).
- D6 🧰/🎓 obaveštenja: `scheduled_notification` (`send_at = endAt − notifyBeforeMin`), job + `JavaMailSender` → Mailpit, link „Produži“ samo ako je dozvoljeno, pomeranje posle produženja, `GET/PUT /api/users/me/settings`.

### Faza E — performanse i bezbednost

- E1 🧰 k6 skripta: 2000 istovremenih kupovina karticom (seed 2000 kupaca/kartica preko seeder-a). 🎓 SQL provera posle testa: nema duple naplate, nema negativnog stanja; tabela problem → korak → komponenta → mehanizam.
- E2 🎓 PCI DSS za moj deo: PAN šifrovan + heš, CVV se ne čuva, maskiranje u logovima, TLS 1.3, audit događaji.

---

## 6. Šta da naučim (fokus)

**Kafka:** particije i ključ poruke (redosled), consumer grupe i rebalans, manual ack i kada se commit-uje offset u odnosu na DB transakciju, at-least-once + idempotentni consumer, idempotentni producer (šta garantuje, šta ne), transactional outbox (dual-write problem), retry, dead-letter tema, otrovne poruke.

**Plaćanja:** autorizacija/rezervacija vs. capture/settlement; idempotencija na svakom sloju (Idempotency-Key, UNIQUE ograničenja, STAN+timestamp); mašine stanja sa uslovnim `UPDATE … WHERE status = ?` i istorijom prelaza; reconciliation (redirect nije dokaz); novac kao `BigDecimal`, valuta uz svaki iznos, zaključan kurs; atomska rezervacija (specijalni slučaj 8); refund/reversal kao nova transakcija (`parent_tx_id`); HMAC potpis + zaštita od replay-a; PCI DSS 3/4/8/10.

**Kasnije (ideja):** moj Rust sistem za obradu plaćanja + ledger mogao bi da stoji iza `LedgerClient` interfejsa u banci (dogovor sa Vasilijem) ili kao nov plug-in u PSP-u — tek posle KO.
