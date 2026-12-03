package rs.sep.bank.card;

import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.form.PaymentFormHandler;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;

/**
 * Korak 3 za karticu: PaymentFormService pronalazi ovaj handler po metodi CARD
 * i vraca PSP-u PAYMENT_URL do stranice za unos kartice.
 */
@Component
public class CardFormHandler implements PaymentFormHandler {

    static final String PAGE_PATH = "/pay/card/{paymentId}";

    private final CardProperties properties;
    private final PaymentLinkSigner linkSigner;

    public CardFormHandler(CardProperties properties, PaymentLinkSigner linkSigner) {
        if (properties.publicUrl() == null || properties.publicUrl().isBlank()) {
            throw new IllegalStateException("sep.card.public-url is not set");
        }
        this.properties = properties;
        this.linkSigner = linkSigner;
    }

    @Override
    public PaymentMethod method() {
        return PaymentMethod.CARD;
    }

    @Override
    public PaymentFormResponseDTO buildResponse(PaymentForm form) {
        return new PaymentFormResponseDTO(
                form.getPaymentId(), PaymentMethod.CARD, form.getExpiresAt(), null, null, paymentUrl(form.getPaymentId()));
    }

    String paymentUrl(String paymentId) {
        return UriComponentsBuilder.fromUriString(properties.publicUrl())
                .path(PAGE_PATH)
                .queryParam("t", linkSigner.token(paymentId))
                .buildAndExpand(paymentId)
                .toUriString();
    }
}
