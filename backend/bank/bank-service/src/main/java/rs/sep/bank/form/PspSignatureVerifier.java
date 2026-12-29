package rs.sep.bank.form;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import rs.sep.bank.exception.InvalidSignatureException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class PspSignatureVerifier {

    private static final long MAX_AGE_SECONDS = 300;

    private final byte[] secret;
    private final Clock clock;

    public PspSignatureVerifier(@Value("${sep.psp.hmac-secret}") String secret, Clock clock) {
        if (secret.isBlank()) {
            throw new IllegalStateException("sep.psp.hmac-secret is not set");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public void verify(String path, String timestamp, String signature, String body) {
        if (timestamp == null || signature == null) {
            throw new InvalidSignatureException();
        }

        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new InvalidSignatureException();
        }
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - sentAt) > MAX_AGE_SECONDS) {
            throw new InvalidSignatureException();
        }

        String expected = sign(path, timestamp, body);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidSignatureException();
        }
    }

    private String sign(String path, String timestamp, String body) {
        try {
            String bodyHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
            String canonical = "POST\n" + path + "\n" + timestamp + "\n" + bodyHash;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}