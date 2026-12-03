package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignerTest {

    private static final byte[] BODY = "{\"merchantOrderId\":\"o-1\"}".getBytes(StandardCharsets.UTF_8);

    private final HmacSigner signer = new HmacSigner();

    @Test
    void signsCanonicalStringLikeAnIndependentImplementation() {
        // Expected value computed outside Java, with openssl:
        //   H=$(printf '%s' '{"merchantOrderId":"o-1"}' | openssl dgst -sha256 -hex)
        //   printf 'POST\n/api/v1/payments\n1764000000\nnonce-1\n%s' "$H" | openssl dgst -sha256 -hmac test-secret -binary | base64
        // It also equals the test vector in the team plan (Task 09), so both sides of the contract agree.
        assertThat(signer.sign("test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY))
                .isEqualTo("0g2gfjiH0RnKNxWbSkMISrxKx0zdAgWb1H/5Eqir0gI=");
    }

    @Test
    void sameInputGivesSameSignature() {
        assertThat(sign(BODY)).isEqualTo(sign(BODY));
    }

    @Test
    void changingTheBodyChangesTheSignature() {
        byte[] tampered = "{\"merchantOrderId\":\"o-2\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(sign(tampered)).isNotEqualTo(sign(BODY));
    }

    @Test
    void everyCanonicalPartIsCovered() {
        String original = sign(BODY);

        assertThat(signer.sign("other-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isNotEqualTo(original);
        assertThat(signer.sign("test-secret", "PUT", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isNotEqualTo(original);
        assertThat(signer.sign("test-secret", "POST", "/api/v1/refunds", 1764000000L, "nonce-1", BODY)).isNotEqualTo(original);
        assertThat(signer.sign("test-secret", "POST", "/api/v1/payments", 1764000001L, "nonce-1", BODY)).isNotEqualTo(original);
        assertThat(signer.sign("test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-2", BODY)).isNotEqualTo(original);
    }

    @Test
    void emptyBodyCanBeSigned() {
        assertThat(signer.sign("test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", new byte[0]))
                .isNotBlank()
                .isNotEqualTo(sign(BODY));
    }

    // --- matches: checking a signature someone else made ---

    @Test
    void matchesAcceptsTheIndependentVector() {
        assertThat(signer.matches("0g2gfjiH0RnKNxWbSkMISrxKx0zdAgWb1H/5Eqir0gI=",
                "test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isTrue();
    }

    @Test
    void matchesRejectsOneChangedCharacter() {
        assertThat(signer.matches("1g2gfjiH0RnKNxWbSkMISrxKx0zdAgWb1H/5Eqir0gI=",
                "test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isFalse();
    }

    @Test
    void matchesRejectsTamperedBody() {
        byte[] tampered = "{\"merchantOrderId\":\"o-2\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(signer.matches(sign(BODY), "test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", tampered))
                .isFalse();
    }

    @Test
    void matchesRejectsSignatureMadeWithAnotherSecret() {
        String forged = signer.sign("attacker-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY);

        assertThat(signer.matches(forged, "test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY))
                .isFalse();
    }

    @Test
    void matchesRejectsMissingSignatureOrUnconfiguredSecret() {
        assertThat(signer.matches(null, "test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isFalse();
        assertThat(signer.matches(sign(BODY), "", "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isFalse();
        assertThat(signer.matches(sign(BODY), null, "POST", "/api/v1/payments", 1764000000L, "nonce-1", BODY)).isFalse();
    }

    private String sign(byte[] body) {
        return signer.sign("test-secret", "POST", "/api/v1/payments", 1764000000L, "nonce-1", body);
    }
}
