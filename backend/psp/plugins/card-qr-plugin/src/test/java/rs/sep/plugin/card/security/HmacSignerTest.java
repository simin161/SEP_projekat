package rs.sep.plugin.card.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Test vektori su iz docs/student2/banka-api-za-plugin.md (Vasilije ih je izracunao u banci). */
class HmacSignerTest {

    private static final String BANK_KEY = "dev-bank-psp-secret-change-me";
    private static final String BANK_TS = "1764870000";

    @Test
    void createFormVectorMatchesBank() {
        String body = "{\"merchantId\":\"PARKING-001\",\"amount\":10,\"currency\":\"EUR\",\"stan\":42,"
                + "\"pspTimestamp\":\"2026-12-04T18:30:00Z\",\"method\":\"IPS_QR\"}";

        assertThat(HmacSigner.sha256Hex(body))
                .isEqualTo("d259b5832bb96496e9d3a9419a70ee8831abd47a0860098aa607580d4344333a");
        assertThat(new HmacSigner(BANK_KEY).signPost("/api/psp/payment-forms", BANK_TS, body))
                .isEqualTo("huYC99Ry7DULhqrXFj2xBfxpq85rVS9tr0jS1h9supE=");
    }

    @Test
    void statusVectorMatchesBank() {
        String body = "{\"merchantId\":\"PARKING-001\",\"stan\":42,\"pspTimestamp\":\"2026-12-04T18:30:00Z\"}";

        assertThat(HmacSigner.sha256Hex(body))
                .isEqualTo("9c9a48dfa10e2feacbebcfea22aed143e3097bf199f9aaeacc6107767a343077");
        assertThat(new HmacSigner(BANK_KEY).signPost("/api/psp/payment-forms/status", BANK_TS, body))
                .isEqualTo("D3VRlaJe2SA8jxUZmd9Fihx5q61Ao8io+4siamnRfzo=");
    }

    @Test
    void vectorFromVasilijesMessage() {
        String body = "{\"merchantId\":\"PARKING-001\",\"amount\":350.00,\"currency\":\"RSD\",\"stan\":1,"
                + "\"pspTimestamp\":\"2026-12-03T20:00:00Z\",\"method\":\"IPS_QR\"}";

        assertThat(new HmacSigner("test-secret").signPost("/api/psp/payment-forms", "1764790000", body))
                .isEqualTo("ETG802EmSulbTr4vvqSNWJOKohTWyObS6ITkJLd2pds=");
    }

    @Test
    void sameAmountWrittenDifferentlyGivesDifferentSignature() {
        HmacSigner signer = new HmacSigner(BANK_KEY);
        String a = signer.signPost("/api/psp/payment-forms", BANK_TS, "{\"amount\":350.00}");
        String b = signer.signPost("/api/psp/payment-forms", BANK_TS, "{\"amount\":350.0}");

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void pathAndTimestampArePartOfTheSignature() {
        HmacSigner signer = new HmacSigner(BANK_KEY);
        String body = "{}";
        String original = signer.signPost("/api/psp/payment-forms", BANK_TS, body);

        assertThat(signer.signPost("/api/psp/payment-forms/status", BANK_TS, body)).isNotEqualTo(original);
        assertThat(signer.signPost("/api/psp/payment-forms", "1764870001", body)).isNotEqualTo(original);
    }

    @Test
    void blankSecretIsRejected() {
        assertThatThrownBy(() -> new HmacSigner(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HmacSigner(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
