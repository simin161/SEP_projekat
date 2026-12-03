package rs.sep.bank.card;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentFormStatus;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.repository.PaymentFormRepository;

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
                stateOf(form));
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
