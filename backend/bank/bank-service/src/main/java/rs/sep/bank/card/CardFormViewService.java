package rs.sep.bank.card;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentFormStatus;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.repository.PaymentFormRepository;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CardFormViewService {

    private final PaymentFormRepository paymentFormRepository;
    private final Clock clock;

    /** Prazno ako forma ne postoji ili nije kartična. */
    @Transactional(readOnly = true)
    public Optional<CardFormView> find(String paymentId) {
        return paymentFormRepository.findById(paymentId)
                .filter(form -> form.getMethod() == PaymentMethod.CARD)
                .map(this::toView);
    }

    private CardFormView toView(PaymentForm form) {
        return new CardFormView(
                form.getPaymentId(),
                form.getMerchant().getName(),
                form.getAmount(),
                form.getCurrency(),
                form.getExpiresAt(),
                stateOf(form),
                safeReturnUrl(form.getReturnUrl()));
    }

    /**
     * returnUrl stize od PSP-a (potpisan zahtev), ali ide u href na nasoj stranici: dozvoljen je samo
     * http(s), da npr. "javascript:..." nikad ne postane link.
     */
    static String safeReturnUrl(String returnUrl) {
        if (returnUrl == null || returnUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = new URI(returnUrl.trim());
            String scheme = uri.getScheme();
            boolean web = "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
            return web && uri.getHost() != null ? uri.toString() : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private CardFormView.State stateOf(PaymentForm form) {
        if (form.getStatus() == PaymentFormStatus.USED) {
            return CardFormView.State.USED;
        }
        if (form.getStatus() == PaymentFormStatus.EXPIRED || !form.getExpiresAt().isAfter(clock.instant())) {
            return CardFormView.State.EXPIRED;
        }
        return CardFormView.State.PAYABLE;
    }
}
