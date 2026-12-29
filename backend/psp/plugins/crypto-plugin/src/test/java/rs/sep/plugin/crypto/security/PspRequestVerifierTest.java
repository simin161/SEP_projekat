package rs.sep.plugin.crypto.security;

import org.junit.jupiter.api.Test;
import rs.sep.plugin.crypto.config.PspProperties;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PspRequestVerifierTest {

    private static final String KEY = "dev-psp-plugin-secret-change-me";
    private static final long TS = 1796472000L;
    private static final String PATH = "/api/v1/attempts";
    private static final String BODY = "{\"attemptId\":\"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c\",\"method\":\"IPS_QR\","
            + "\"amount\":350.00,\"currency\":\"RSD\",\"bankMerchantId\":\"PARKING-001\"}";
    private static final String CONTRACT_SIGNATURE = "2//tGZ5vE4VDlngMNiitlB8Dhdh5Z0oao8nGkFQYIbg=";

    private static PspRequestVerifier verifierAt(long epochSecond) {
        return new PspRequestVerifier(new PspProperties(KEY),
                Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC));
    }

    private static boolean check(long now, String method, String path, String body) {
        return verifierAt(now).isValid(method, path, String.valueOf(TS), CONTRACT_SIGNATURE, body);
    }

    @Test
    void acceptsSignatureFromThePspContract() {
        assertThat(check(TS, "POST", PATH, BODY)).isTrue();
    }

    @Test
    void acceptsOwnSignature() {
        String path = PATH + "/5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c";
        String signature = new HmacSigner(KEY).sign("GET", path, String.valueOf(TS), "");

        assertThat(verifierAt(TS).isValid("GET", path, String.valueOf(TS), signature, "")).isTrue();
        assertThat(verifierAt(TS).isValid("GET", path, String.valueOf(TS), signature, null)).isTrue();
    }

    @Test
    void rejectsChangedBody() {
        assertThat(check(TS, "POST", PATH, BODY.replace("350.00", "1.00"))).isFalse();
    }

    @Test
    void rejectsOtherPathOrMethod() {
        assertThat(check(TS, "POST", "/api/v1/refunds", BODY)).isFalse();
        assertThat(check(TS, "GET", PATH, BODY)).isFalse();
    }

    @Test
    void rejectsTimestampOlderThan300s() {
        assertThat(check(TS + 300, "POST", PATH, BODY)).isTrue();
        assertThat(check(TS + 301, "POST", PATH, BODY)).isFalse();
        assertThat(check(TS - 301, "POST", PATH, BODY)).isFalse();
    }

    @Test
    void rejectsMissingHeaders() {
        PspRequestVerifier verifier = verifierAt(TS);

        assertThat(verifier.isValid("POST", PATH, null, CONTRACT_SIGNATURE, BODY)).isFalse();
        assertThat(verifier.isValid("POST", PATH, String.valueOf(TS), null, BODY)).isFalse();
        assertThat(verifier.isValid("POST", PATH, "not-a-number", CONTRACT_SIGNATURE, BODY)).isFalse();
    }

    @Test
    void refusesToStartWithoutSecret() {
        assertThatThrownBy(() -> new HmacSigner("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HmacSigner(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
