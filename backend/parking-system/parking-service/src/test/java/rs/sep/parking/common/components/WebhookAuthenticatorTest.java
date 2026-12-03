package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import rs.sep.parking.config.PspClientProperties;
import rs.sep.parking.exceptions.InvalidWebhookSignatureException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookAuthenticatorTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:30:00Z");
    private static final String SECRET = "test-webhook-secret";
    private static final byte[] BODY = "{\"eventId\":\"evt-1\"}".getBytes(StandardCharsets.UTF_8);

    private final HmacSigner signer = new HmacSigner();
    private final WebhookAuthenticator authenticator = new WebhookAuthenticator(signer,
            new PspClientProperties("http://psp.test", "parking-test", "api-secret", SECRET),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void validSignatureIsAccepted() {
        long ts = NOW.getEpochSecond();

        assertThatNoException().isThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", sign(ts, "evt-1", BODY), BODY));
    }

    @ParameterizedTest
    @ValueSource(longs = {-300, 300})
    void timestampAtTheEdgeOfTheWindowIsAccepted(long offsetSeconds) {
        long ts = NOW.getEpochSecond() + offsetSeconds;

        assertThatNoException().isThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", sign(ts, "evt-1", BODY), BODY));
    }

    @ParameterizedTest
    @ValueSource(longs = {-301, 301})
    void timestampOutsideTheWindowIsRejectedEvenWithValidSignature(long offsetSeconds) {
        long ts = NOW.getEpochSecond() + offsetSeconds;

        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", sign(ts, "evt-1", BODY), BODY))
                .isInstanceOf(InvalidWebhookSignatureException.class)
                .hasMessage("Timestamp outside the allowed window");
    }

    @Test
    void missingHeadersAreRejected() {
        long ts = NOW.getEpochSecond();
        String signature = sign(ts, "evt-1", BODY);

        assertThatThrownBy(() -> authenticator.verify(null, "evt-1", signature, BODY))
                .hasMessage("Missing signature headers");
        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), " ", signature, BODY))
                .hasMessage("Missing signature headers");
        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", null, BODY))
                .hasMessage("Missing signature headers");
    }

    @Test
    void malformedTimestampIsRejected() {
        assertThatThrownBy(() -> authenticator.verify("yesterday", "evt-1", "sig", BODY))
                .isInstanceOf(InvalidWebhookSignatureException.class)
                .hasMessage("Malformed timestamp");
    }

    @Test
    void tamperedBodyIsRejected() {
        long ts = NOW.getEpochSecond();
        String signature = sign(ts, "evt-1", BODY);
        byte[] tampered = "{\"eventId\":\"evt-2\"}".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", signature, tampered))
                .isInstanceOf(InvalidWebhookSignatureException.class)
                .hasMessage("Signature does not match");
    }

    @Test
    void signatureForAnotherNonceIsRejected() {
        long ts = NOW.getEpochSecond();

        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-2", sign(ts, "evt-1", BODY), BODY))
                .hasMessage("Signature does not match");
    }

    @Test
    void signatureMadeWithAnotherSecretIsRejected() {
        long ts = NOW.getEpochSecond();
        String forged = signer.sign("attacker-secret", "POST", WebhookAuthenticator.PATH, ts, "evt-1", BODY);

        assertThatThrownBy(() -> authenticator.verify(Long.toString(ts), "evt-1", forged, BODY))
                .hasMessage("Signature does not match");
    }

    @Test
    void unconfiguredSecretRejectsEverything() {
        WebhookAuthenticator unconfigured = new WebhookAuthenticator(signer,
                new PspClientProperties("http://psp.test", "parking-test", "api-secret", ""),
                Clock.fixed(NOW, ZoneOffset.UTC));
        long ts = NOW.getEpochSecond();

        // Even a signature that would be valid with the real secret must not pass while no secret is configured.
        assertThatThrownBy(() -> unconfigured.verify(Long.toString(ts), "evt-1", sign(ts, "evt-1", BODY), BODY))
                .isInstanceOf(InvalidWebhookSignatureException.class)
                .hasMessage("Signature does not match");
    }

    private String sign(long ts, String nonce, byte[] body) {
        return signer.sign(SECRET, "POST", WebhookAuthenticator.PATH, ts, nonce, body);
    }
}
