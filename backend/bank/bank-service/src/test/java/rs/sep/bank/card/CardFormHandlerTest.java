package rs.sep.bank.card;

import org.junit.jupiter.api.Test;
import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CardFormHandlerTest {

    private static final String SECRET = "test-only-link-secret-0123456789abcdef";

    private final PaymentLinkSigner signer = new PaymentLinkSigner(properties("http://localhost:8086", SECRET));
    private final CardFormHandler handler = new CardFormHandler(properties("http://localhost:8086", SECRET), signer);

    private static CardProperties properties(String publicUrl, String secret) {
        return new CardProperties(publicUrl, secret, new CardProperties.Keys(null, null, null), false);
    }

    @Test
    void handlesCardMethod() {
        assertThat(handler.method()).isEqualTo(PaymentMethod.CARD);
    }

    @Test
    void returnsSignedPaymentUrlAndNoQr() {
        Instant expiresAt = Instant.parse("2026-12-03T12:15:00Z");
        PaymentForm form = PaymentForm.builder()
                .paymentId("100042")
                .method(PaymentMethod.CARD)
                .amount(new BigDecimal("350.00"))
                .currency("RSD")
                .expiresAt(expiresAt)
                .build();

        PaymentFormResponseDTO response = handler.buildResponse(form);

        assertThat(response.paymentId()).isEqualTo("100042");
        assertThat(response.method()).isEqualTo(PaymentMethod.CARD);
        assertThat(response.expiresAt()).isEqualTo(expiresAt);
        assertThat(response.qrText()).isNull();
        assertThat(response.qrImage()).isNull();
        assertThat(response.paymentUrl())
                .isEqualTo("http://localhost:8086/pay/card/100042?t=" + signer.token("100042"));
    }

    @Test
    void sameFormGetsSameUrlWhenPspRepeatsTheRequest() {
        assertThat(handler.paymentUrl("100042")).isEqualTo(handler.paymentUrl("100042"));
    }

    @Test
    void refusesMissingPublicUrl() {
        assertThatThrownBy(() -> new CardFormHandler(properties(" ", SECRET), signer))
                .isInstanceOf(IllegalStateException.class);
    }
}
