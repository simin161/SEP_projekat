package rs.sep.plugin.card.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** Vektor iz docs/student2/plugin-psp-ugovor.md, sekcija 2. */
class PspRequestVerifierTest {

    private static final String KEY = "dev-psp-plugin-secret-change-me";
    private static final long TS = 1796472000L;
    private static final String PATH = "/api/v1/attempts";
    private static final String BODY = "{\"attemptId\":\"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c\",\"method\":\"IPS_QR\","
            + "\"amount\":350.00,\"currency\":\"RSD\",\"bankMerchantId\":\"PARKING-001\"}";
    private static final String SIGNATURE = "2//tGZ5vE4VDlngMNiitlB8Dhdh5Z0oao8nGkFQYIbg=";

    private static PspRequestVerifier verifierAt(long epochSecond) {
        return new PspRequestVerifier(new PspProperties(KEY),
                Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC));
    }

    @Test
    void contractVectorIsAccepted() {
        assertThat(verifierAt(TS).isValid("POST", PATH, String.valueOf(TS), SIGNATURE, BODY)).isTrue();
    }

    @Test
    void changedBodyIsRejected() {
        String tampered = BODY.replace("350.00", "1.00");
        assertThat(verifierAt(TS).isValid("POST", PATH, String.valueOf(TS), SIGNATURE, tampered)).isFalse();
    }

    @Test
    void otherPathOrMethodIsRejected() {
        assertThat(verifierAt(TS).isValid("POST", "/api/v1/other", String.valueOf(TS), SIGNATURE, BODY)).isFalse();
        assertThat(verifierAt(TS).isValid("GET", PATH, String.valueOf(TS), SIGNATURE, BODY)).isFalse();
    }

    @Test
    void timeWindowIsFiveMinutesBothWays() {
        String ts = String.valueOf(TS);
        assertThat(verifierAt(TS + 300).isValid("POST", PATH, ts, SIGNATURE, BODY)).isTrue();
        assertThat(verifierAt(TS + 301).isValid("POST", PATH, ts, SIGNATURE, BODY)).isFalse();
        assertThat(verifierAt(TS - 301).isValid("POST", PATH, ts, SIGNATURE, BODY)).isFalse();
    }

    @Test
    void missingOrBrokenHeadersAreRejected() {
        PspRequestVerifier verifier = verifierAt(TS);
        assertThat(verifier.isValid("POST", PATH, null, SIGNATURE, BODY)).isFalse();
        assertThat(verifier.isValid("POST", PATH, String.valueOf(TS), null, BODY)).isFalse();
        assertThat(verifier.isValid("POST", PATH, "not-a-number", SIGNATURE, BODY)).isFalse();
    }

    @Test
    void getWithEmptyBodyCanBeSignedAndVerified() {
        String path = "/api/v1/attempts/5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c";
        String signature = new HmacSigner(KEY).sign("GET", path, String.valueOf(TS), "");

        assertThat(verifierAt(TS).isValid("GET", path, String.valueOf(TS), signature, "")).isTrue();
        assertThat(verifierAt(TS).isValid("GET", path, String.valueOf(TS), signature, null)).isTrue();
    }
}
