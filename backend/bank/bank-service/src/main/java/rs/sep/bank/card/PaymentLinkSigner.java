package rs.sep.bank.card;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Token u PAYMENT_URL-u: HMAC-SHA256(linkSecret, paymentId).
 * payment_id je redni broj (payment_id_seq), pa bez tokena svako moze da otvori tudju formu.
 * Token se ne cuva u bazi: uvek se moze ponovo izracunati, i kad PSP ponovi isti zahtev za formu.
 */
@Component
public class PaymentLinkSigner {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKeySpec key;

    public PaymentLinkSigner(CardProperties properties) {
        String secret = properties.linkSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("sep.card.link-secret must be at least 32 bytes");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public String token(String paymentId) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac(paymentId));
    }

    public boolean isValid(String paymentId, String token) {
        if (paymentId == null || token == null) {
            return false;
        }
        byte[] expected = token(paymentId).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = token.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private byte[] mac(String paymentId) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(paymentId.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign payment link", e);
        }
    }
}
