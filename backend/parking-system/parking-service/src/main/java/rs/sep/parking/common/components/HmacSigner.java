package rs.sep.parking.common.components;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Signs requests between the parking system and the PSP (contract agreed with the PSP side):
 * <pre>
 * canonical = METHOD + "\n" + PATH + "\n" + timestamp + "\n" + nonce + "\n" + hex(SHA-256(body))
 * signature = Base64(HMAC-SHA256(secret, canonical))
 * </pre>
 * Method, path and body hash bind the signature to this exact request; timestamp and nonce stop replays.
 */
@Component
public class HmacSigner {

    private static final String HMAC_SHA256 = "HmacSHA256";

    public String sign(String secret, String method, String path, long timestamp, String nonce, byte[] body) {
        String canonical = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body);
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot compute " + HMAC_SHA256, e);
        }
    }

    public boolean matches(String expected, String secret, String method, String path, long timestamp, String nonce,
                           byte[] body) {
        if (expected == null || secret == null || secret.isEmpty()) {
            return false;
        }
        byte[] actual = sign(secret, method, path, timestamp, nonce, body).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(actual, expected.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
