package rs.sep.psp.security;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class MerchantSignature {

    private static final long MAX_AGE_SECONDS = 300;

    private final Clock clock;

    public MerchantSignature(Clock clock) {
        this.clock = clock;
    }

    public boolean isValid(String secret, String path, String timestamp, String nonce, String signature, String body) {
        return isValid(secret, "POST", path, timestamp, nonce, signature, body);
    }

    /** @param path path with the query string, if there is one: an unsigned query could be changed on the way */
    public boolean isValid(String secret, String method, String path, String timestamp, String nonce,
                           String signature, String body) {
        if (secret == null || timestamp == null || nonce == null || nonce.isBlank() || signature == null) {
            return false;
        }

        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - sentAt) > MAX_AGE_SECONDS) {
            return false;
        }

        String expected = sign(secret, method, path, timestamp, nonce, body);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }

    public String sign(String secret, String path, String timestamp, String nonce, String body) {
        return sign(secret, "POST", path, timestamp, nonce, body);
    }

    private String sign(String secret, String method, String path, String timestamp, String nonce, String body) {
        try {
            String bodyHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
            String canonical = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + bodyHash;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}