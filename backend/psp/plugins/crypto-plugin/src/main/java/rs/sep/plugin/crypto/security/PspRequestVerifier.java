package rs.sep.plugin.crypto.security;

import org.springframework.stereotype.Component;
import rs.sep.plugin.crypto.config.PspProperties;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;

@Component
public class PspRequestVerifier {

    private static final long MAX_AGE_SECONDS = 300;

    private final HmacSigner signer;
    private final Clock clock;

    public PspRequestVerifier(PspProperties properties, Clock clock) {
        this.signer = new HmacSigner(properties.apiSecret());
        this.clock = clock;
    }

    public boolean isValid(String method, String path, String timestamp, String signature, String body) {
        if (timestamp == null || signature == null) {
            return false;
        }

        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(clock.instant().getEpochSecond() - sentAt) > MAX_AGE_SECONDS) {
            return false;
        }

        String expected = signer.sign(method, path, timestamp, body == null ? "" : body);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }
}
