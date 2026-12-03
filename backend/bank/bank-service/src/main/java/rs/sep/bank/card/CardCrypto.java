package rs.sep.bank.card;

import org.springframework.stereotype.Component;

/**
 * Kriptografija podataka kartice (PCI DSS zahtev 3).
 * Kljucevi su u CardProperties.keys() (Base64, po 32 bajta).
 *
 * TODO(student 2): implementirati. Dok metode bacaju UnsupportedOperationException,
 * DemoCardSeeder preskace ubacivanje kartica, a placanje karticom ne radi.
 */
@Component
public class CardCrypto {

    private final CardProperties.Keys keys;

    public CardCrypto(CardProperties properties) {
        this.keys = properties.keys();
    }

    /**
     * Sifrovan PAN za kolonu card.pan_enc.
     * Predlog: AES/GCM/NoPadding, nasumican IV od 12 bajtova ispred sifrata
     * (isto kao psp-core rs.sep.psp.util.EncryptionService).
     */
    public byte[] encryptPan(String pan) {
        throw new UnsupportedOperationException("TODO(student 2): CardCrypto.encryptPan");
    }

    /** Desifrovan PAN. Treba samo ako se PAN nekad mora prikazati ili poslati dalje. */
    public String decryptPan(byte[] panEnc) {
        throw new UnsupportedOperationException("TODO(student 2): CardCrypto.decryptPan");
    }

    /**
     * Deterministicki HMAC-SHA256(panHash kljuc, PAN) za kolonu card.pan_hash.
     * Isti PAN uvek daje isti heš, pa se kartica nalazi bez desifrovanja svih redova.
     */
    public byte[] panHash(String pan) {
        throw new UnsupportedOperationException("TODO(student 2): CardCrypto.panHash");
    }

    /**
     * CVV koji banka "izdaje" za karticu: izvodi se iz PAN-a, isteka i service_code,
     * pa se nikad ne cuva (PCI DSS 3.3.1: zabranjeno cuvanje CVV-a posle autorizacije).
     * Predlog: HMAC-SHA256(cvv kljuc, PAN + MMYY + serviceCode), pa 3 decimalne cifre.
     */
    public String cvv(String pan, int expiryMonth, int expiryYear, String serviceCode) {
        throw new UnsupportedOperationException("TODO(student 2): CardCrypto.cvv");
    }
}
