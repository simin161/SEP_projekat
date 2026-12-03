package rs.sep.bank.card;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentLinkSignerTest {

    private static PaymentLinkSigner signer(String secret) {
        return new PaymentLinkSigner(new CardProperties("http://localhost:8086", secret,
                new CardProperties.Keys(null, null, null), false));
    }

    private final PaymentLinkSigner signer = signer("test-only-link-secret-0123456789abcdef");

    @Test
    void acceptsOwnToken() {
        assertThat(signer.isValid("100042", signer.token("100042"))).isTrue();
    }

    @Test
    void tokenIsUrlSafe() {
        assertThat(signer.token("100042")).matches("^[A-Za-z0-9_-]+$");
    }

    @Test
    void rejectsTokenOfAnotherPayment() {
        assertThat(signer.isValid("100043", signer.token("100042"))).isFalse();
    }

    @Test
    void rejectsMissingOrForgedToken() {
        assertThat(signer.isValid("100042", null)).isFalse();
        assertThat(signer.isValid("100042", "")).isFalse();
        assertThat(signer.isValid("100042", "forged")).isFalse();
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        String foreign = signer("another-test-link-secret-0123456789abc").token("100042");
        assertThat(signer.isValid("100042", foreign)).isFalse();
    }

    @Test
    void refusesShortSecret() {
        assertThatThrownBy(() -> signer("short")).isInstanceOf(IllegalStateException.class);
    }
}
