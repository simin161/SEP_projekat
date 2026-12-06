# Plan za plug-in i karticu (student 2), od 5. decembra 2026

Rok: **nedelja 6. decembra oko 17h** (dogovor sa Vasilijem).

Podela (Vasilije, 4.12.):
- **Vasilije: PSP core za plaćanje.** Prijem od parkinga (HMAC, čuvanje plaćanja, `checkoutUrl`),
  checkout stranica, klik na metod → PSP zove plug-in → QR ili link za karticu, prikaz QR-a i
  statusa, prijem rezultata od plug-ina → webhook parkingu.
- **Maksim: plug-in + kartica.** Plug-in prima „napravi pokušaj” od PSP-a, plug-in → banka sa
  HMAC-om, callback od banke (8083) + javljanje rezultata PSP-u, reconciler (status u banci),
  kartica u banci (`CardPaymentService`).

Ugovor sa bankom: [`banka-api-za-plugin.md`](banka-api-za-plugin.md) (Vasilije, stanje master posle
`ae87c36`, FX za QR).

## Šta je urađeno, a šta ne (proveren `origin/master`, 5.12.)

| Deo | Stanje |
| --- | --- |
| Banka: forma (korak 3), HMAC na `/api/psp/payment-forms`, callback posle commit-a, `fail()`, `returnUrl`, status po STAN-u, istek forme, FX u RSD za QR | **gotovo** (Vasilije) |
| Banka: stranica za karticu (`/pay/card/{id}`), potpisan link, demo kartice i forme | **gotovo** (ja) |
| Banka: `CardCrypto` (šifrovanje PAN-a, heš, CVV) | **nije**: kostur, baca `UnsupportedOperationException` |
| Banka: `CardPaymentService.pay()` | **nije**: kostur, baca „not implemented” |
| Plug-in: šema (`card_payment`, `callback_inbox`, `stan_seq`), entiteti, repozitorijumi, DTO-ovi | **gotovo** |
| Plug-in: `RestBankClient.createForm` | postoji, ali **bez HMAC-a** (banka sad vraća 401) i bez `returnUrl` |
| Plug-in: `RestBankClient.status` | **nije**: baca, a endpoint u banci sad postoji |
| Plug-in: `POST /api/v1/attempts`, servis, callback endpoint, javljanje PSP-u, reconciler | **nije** |
| Plug-in: `SecurityConfig` | sve `denyAll` |
| PSP core: tok plaćanja | **nije**: sada radi Vasilije |
| PSP core: dashboard (tara) | u `master`-u do `01e7e20`; **klijentski portal sa uključivanjem metoda** (`0769936`) i pretraga audit loga (`a8bd807`) su samo na `feature/psp-dashboard` — bitno za Vasilijev checkout (aktivne metode) |
| Parking → PSP (simin161) | gotovo: `HttpPspClient` (HMAC `X-Merchant-Id`, `X-Timestamp`, `X-Nonce`, `X-Signature`, `Idempotency-Key`), webhook endpoint, aktivacija sesije |

Okruženje na ovom računaru: **nema JDK 25** (ima 11, 17, 21, 23), a projekat ga traži; Docker
Desktop nije pokrenut. Privremeno: build sa JDK 23 i `-Djava.version=23`, uz prazan Maven
settings (`<settings/>`), jer `~/.m2/settings.xml` vodi na fakultetski GitLab koji vraća 401.

Grana: `feature/card-payment` = `origin/master` (do `4bcede5`) + dokumenti u `docs/student2`.

## Stanje koraka

| # | stanje |
| --- | --- |
| 0 | **gotovo** (5. 12.): `origin/master` spojen; plug-in se kompajlira (još nema testova), banka 61/61 testova |
| 1 | **ide Vasiliju**: [`plugin-psp-ugovor.md`](plugin-psp-ugovor.md), čeka potvrdu pitanja iz sekcije 5 |
| 2 | **gotovo**: `HmacSigner` (vektori banke prolaze), `createForm` šalje potpisan String, `returnUrl`; plug-in 9/9 testova |
| 3 | **gotovo**: `POST /api/v1/attempts` + `GET /api/v1/attempts/{id}`, HMAC od PSP-a, idempotentno; plug-in 36/36 testova, ručno provereno sa pravom bankom (QR, FX, kartica, 409, 422, banka dole → 502 → ponovo isti pokušaj → ista forma) |
| 4 | **gotovo**: `POST /api/v1/bank/callbacks`; callback se potvrđuje potpisanim statusom u banci (callback nije potpisan); inbox + uslovni prelaz + outbox u jednoj transakciji; `RestBankClient.status()` urađen ovde (iz koraka 6); plug-in 48/48; ručno: marko SUCCEEDED, petar FAILED, lažni callback ne menja stanje |
| 5 | **gotovo**: `OutboxPublisher` (svake 1 s, `FOR UPDATE SKIP LOCKED`, ključ `attemptId`, `acks=all`, idempotentni producer); plug-in 53/53; ručno: poruke u temi, pad Kafke ne utiče na plaćanje, poruka ode kad se Kafka vrati |
| 6 | **gotovo**: `Reconciler` (svakih 30 s, `SKIP LOCKED` + `next_check_at`, ishod kroz isti `apply` kao callback; 404 posle 20 min → FAILED; `ERROR` nije automatski konačan); plug-in 62/62; ručno: izgubljen callback (plug-in ugašen) → SUCCEEDED, istekla forma → EXPIRED, oba u Kafki |
| 7 | **gotovo**: `CardCrypto` (PAN AES-256-GCM sa nasumičnim IV, `pan_hash` = HMAC-SHA256, CVV izveden HMAC-om i nikad sačuvan, tri odvojena ključa); banka 71/71 (openssl vektori); ručno: `DemoCardSeeder` ubacuje 4 kartice, PAN nije čitljiv u bazi, restart bez duplikata |
| 8 | **gotovo**: `CardPaymentService.pay()` (Lun, istek, kartica po `pan_hash`, ACTIVE, ime, CVV `MessageDigest.isEqual`, valuta računa; svaki neuspeh troši formu preko `fail()`, kupac vidi opštu poruku), dugme „Back to merchant” na `returnUrl` (samo http/https); banka 87/87; ručno kroz browser: plug-in → forma → marko uspeh, pogrešan CVV → FAILED, link posle toga „already used”, oba ishoda u plug-inu i Kafki |
| 9 | **gotovo, PSP simuliran**: Vasilijev tok plaćanja u psp-core još ne postoji (6. 12.), pa ceo tok ide preko [`demo/psp-sim.ps1`](demo/psp-sim.ps1) (isti potpis kao PSP); `GET /capabilities` za Tarin registar; `origin/master` spojen; uputstvo [`demo-e2e.md`](demo-e2e.md). Ručno: QR (marko) i kartica (petar) `SUCCEEDED`, kartica bez novca `FAILED`, sve u Kafki; plug-in 64/64, banka 87/87 |

## Redosled

Prvo ono od čega Vasilije zavisi: ugovor plug-in ↔ PSP, pa pravljenje pokušaja (QR na
checkout-u), pa rezultat nazad u PSP. Kartica u banci na kraju, jer QR tok radi i bez nje.

| # | Korak | Zašto sada | Veličina |
| --- | --- | --- | --- |
| 0 | JDK 25 + Docker, grana od `master`-a, build i testovi plug-ina i banke prolaze | bez toga ništa ne mogu da proverim | mali |
| 1 | **Ugovor plug-in ↔ PSP** (`docs/student2/plugin-psp-ugovor.md`) i poruka Vasiliju: `POST /api/v1/attempts`, kako PSP i plug-in potpisuju pozive, oblik rezultata i kanal (Kafka tema `psp.attempt-results`) | Vasilije gradi checkout i prijem rezultata na osnovu ovoga; može odmah da radi sa lažnim plug-inom | mali (samo dokument) |
| 2 | HMAC potpis plug-in → banka (`BankRequestSigner`) + test sa Vasilijevim test vektorima; `createForm` šalje potpisan String; `returnUrl` u zahtevu | banka bez potpisa vraća 401 | mali |
| 3 | `POST /api/v1/attempts`: kontroler + servis, idempotentno po `attemptId`, STAN + vreme, poziv banke, mapiranje u REDIRECT / SHOW_QR | **posle ovoga Vasilijev checkout prikazuje QR** | srednji |
| 4 | `POST /api/v1/bank/callbacks`: `callback_inbox`, uslovni prelaz stanja, outbox tabela | rezultat plaćanja ulazi u plug-in | srednji |
| 5 | Outbox → Kafka `psp.attempt-results` (javljanje PSP-u) | **posle ovoga PSP dobija rezultat**, Vasilije šalje webhook parkingu | srednji |
| 6 | `RestBankClient.status` + reconciler (`@Scheduled`) za PENDING/ERROR, isti prelaz kao callback | kad callback ne stigne (banka ga ne ponavlja) | mali |
| 7 | Kartica u banci: `CardCrypto` | potreban za kartice i za demo seed | mali |
| 8 | Kartica u banci: `CardPaymentService.pay()` sa `fail()` za odbijenu karticu, povratak na `returnUrl` | plaćanje karticom end-to-end | srednji |
| 9 | Ceo tok sa Vasilijevim PSP-om: QR (mobilna banka) i kartica, ručni test po koracima | demo | — |

Svaki korak: kod + testovi koje pokrećem + uputstvo kako da ga ručno proveriš + mali commit.

## Otvorena pitanja za Vasilija (idu uz korak 1)

1. Kako PSP zove plug-in: isti HMAC kao banka (`X-Timestamp`, `X-Signature`, deljen ključ PSP ↔
   plug-in) — predlog, jer plug-in onda za proveru koristi isti kod kojim potpisuje prema banci;
   ili za KT1 bez potpisa u lokalnoj mreži?
2. Rezultat: Kafka tema `psp.attempt-results` (već u konfiguraciji plug-ina i u dizajnu), ključ
   poruke `attemptId`. Da li njegov PSP čita Kafku, ili hoće HTTP poziv?
3. Šta PSP šalje kao `returnUrl` za karticu (adresa checkout-a posle plaćanja)?
