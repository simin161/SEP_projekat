package rs.sep.bank.card;

import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Kriptografija podataka kartice (PCI DSS zahtev 3).
 * Kljucevi su u CardProperties.keys() (Base64, po 32 bajta), svaki za jednu namenu.
 *
 * <p>PAN se nikad ne loguje i ne stavlja u poruke izuzetaka, ni ovde ni kod pozivaoca.
 */
@Component
public class CardCrypto {

    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final Pattern PAN = Pattern.compile("\\d{12,19}");
    private static final Pattern SERVICE_CODE = Pattern.compile("\\d{3}");

    private final SecretKey panEncryptionKey;
    private final SecretKey panHashKey;
    private final SecretKey cvvKey;
    private final SecureRandom random = new SecureRandom();

    public CardCrypto(CardProperties properties) {
        CardProperties.Keys keys = properties.keys();
        if (keys == null) {
            throw new IllegalStateException("sep.card.keys is not set");
        }
        byte[] enc = decodeKey(keys.panEncryption(), "pan-encryption");
        byte[] hash = decodeKey(keys.panHash(), "pan-hash");
        byte[] cvv = decodeKey(keys.cvv(), "cvv");
        // Jedan kljuc = jedna namena: procureo kljuc za heš ne sme da otkrije i CVV-ove.
        if (MessageDigest.isEqual(enc, hash) || MessageDigest.isEqual(enc, cvv) || MessageDigest.isEqual(hash, cvv)) {
            throw new IllegalStateException("sep.card.keys must be three different keys");
        }
        this.panEncryptionKey = new SecretKeySpec(enc, "AES");
        this.panHashKey = new SecretKeySpec(hash, HMAC_SHA256);
        this.cvvKey = new SecretKeySpec(cvv, HMAC_SHA256);
    }

    /**
     * Sifrovan PAN za kolonu card.pan_enc: AES-256-GCM, nasumican IV od 12 bajtova ispred sifrata
     * (isto kao psp-core rs.sep.psp.util.EncryptionService). Izgled: IV(12) | sifrat | tag(16).
     */
    public byte[] encryptPan(String pan) {
        requirePan(pan);
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, panEncryptionKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(pan.getBytes(StandardCharsets.US_ASCII));
            return ByteBuffer.allocate(IV_BYTES + ciphertext.length).put(iv).put(ciphertext).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PAN encryption failed", e);
        }
    }

    /**
     * Desifrovan PAN. Treba samo ako se PAN nekad mora prikazati ili poslati dalje.
     * Izmenjen sifrat ili pogresan kljuc: GCM tag se ne poklapa, baca IllegalStateException.
     */
    public String decryptPan(byte[] panEnc) {
        if (panEnc == null || panEnc.length <= IV_BYTES) {
            throw new IllegalArgumentException("Encrypted PAN is too short");
        }
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, panEncryptionKey, new GCMParameterSpec(TAG_BITS, panEnc, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(panEnc, IV_BYTES, panEnc.length - IV_BYTES);
            return new String(plain, StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PAN decryption failed", e);
        }
    }

    /**
     * Deterministicki HMAC-SHA256(panHash kljuc, PAN) za kolonu card.pan_hash (32 bajta).
     * Isti PAN uvek daje isti heš, pa se kartica nalazi bez desifrovanja svih redova.
     * HMAC a ne obican SHA-256: PAN-ova ima malo (BIN + 9 cifara + Lun), obican heš se probije grubom silom.
     */
    public byte[] panHash(String pan) {
        requirePan(pan);
        return hmac(panHashKey, pan);
    }

    /**
     * CVV koji banka "izdaje" za karticu: izvodi se iz PAN-a, isteka i service_code,
     * pa se nikad ne cuva (PCI DSS 3.3.1: zabranjeno cuvanje CVV-a posle autorizacije).
     * HMAC-SHA256(cvv kljuc, PAN + MMYY + serviceCode), prva 4 bajta kao broj, pa mod 1000 → tri cifre.
     */
    public String cvv(String pan, int expiryMonth, int expiryYear, String serviceCode) {
        requirePan(pan);
        if (expiryMonth < 1 || expiryMonth > 12) {
            throw new IllegalArgumentException("Expiry month must be 1-12");
        }
        if (expiryYear < 2000 || expiryYear > 2099) {
            throw new IllegalArgumentException("Expiry year must be four digits (20YY)");
        }
        if (serviceCode == null || !SERVICE_CODE.matcher(serviceCode).matches()) {
            throw new IllegalArgumentException("Service code must be three digits");
        }
        String input = pan + "%02d%02d".formatted(expiryMonth, expiryYear % 100) + serviceCode;
        byte[] mac = hmac(cvvKey, input);
        long number = ByteBuffer.wrap(mac, 0, 4).getInt() & 0xFFFFFFFFL;
        return "%03d".formatted(number % 1000);
    }

    private static byte[] hmac(SecretKey key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256); // nov po pozivu: Mac nije thread-safe
            mac.init(key);
            return mac.doFinal(data.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC failed", e);
        }
    }

    private static void requirePan(String pan) {
        // Poruka namerno bez vrednosti: PAN ne sme da zavrsi u logu preko izuzetka.
        if (pan == null || !PAN.matcher(pan).matches()) {
            throw new IllegalArgumentException("PAN must be 12-19 digits");
        }
    }

    private static byte[] decodeKey(String base64, String name) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("sep.card.keys." + name + " is not set");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("sep.card.keys." + name + " is not valid Base64");
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("sep.card.keys." + name + " must be " + KEY_BYTES + " bytes, Base64-encoded");
        }
        return bytes;
    }
}
