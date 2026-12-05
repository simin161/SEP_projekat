package rs.sep.parking.common.components;

import org.springframework.stereotype.Component;
import rs.sep.parking.config.PspClientProperties;
import rs.sep.parking.exceptions.InvalidWebhookSignatureException;

import java.time.Clock;

/**
 * Proves a webhook comes from the PSP: signed with the shared webhook secret over this exact request,
 * and sent within the last five minutes.
 */
@Component
public class WebhookAuthenticator {

    public static final String PATH = "/api/psp/webhooks";
    static final long MAX_SKEW_SECONDS = 300;

    private final HmacSigner signer;
    private final PspClientProperties properties;
    private final Clock clock;

    public WebhookAuthenticator(HmacSigner signer, PspClientProperties properties, Clock clock) {
        this.signer = signer;
        this.properties = properties;
        this.clock = clock;
    }

    public void verify(String timestamp, String nonce, String signature, byte[] body) {
        if (isBlank(timestamp) || isBlank(nonce) || isBlank(signature)) {
            throw new InvalidWebhookSignatureException("Missing signature headers");
        }
        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new InvalidWebhookSignatureException("Malformed timestamp");
        }
        if (Math.abs(clock.instant().getEpochSecond() - sentAt) > MAX_SKEW_SECONDS) {
            throw new InvalidWebhookSignatureException("Timestamp outside the allowed window");
        }
        if (!signer.matches(signature, properties.webhookSecret(), "POST", PATH, sentAt, nonce, body)) {
            throw new InvalidWebhookSignatureException("Signature does not match");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
