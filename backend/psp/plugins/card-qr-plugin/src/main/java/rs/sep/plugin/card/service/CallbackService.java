package rs.sep.plugin.card.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.repository.CardPaymentRepository;

import java.util.Objects;
import java.util.Optional;

/**
 * Callback banke (POST /api/v1/bank/callbacks). Callback NIJE potpisan, pa ga plug-in koristi samo
 * kao signal "proveri sad": ishod se uzima iz potpisanog upita za status u banci, ne iz tela callback-a.
 * Lazni callback zato ne moze da zatvori placanje kao uspesno.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CallbackService {

    private final CardPaymentRepository payments;
    private final BankClient bankClient;
    private final PaymentResultService resultService;

    /** Banka nije odgovorila na proveru statusa; pokusaj ostaje otvoren za reconciler. */
    public static class BankUnavailable extends RuntimeException {
        BankUnavailable(Throwable cause) {
            super("Bank unavailable", cause);
        }
    }

    /** @return prazno ako pokusaj sa tim MERCHANT_ID + STAN + PSP_TIMESTAMP ne postoji */
    public Optional<PaymentResultService.Result> handle(BankPaymentResult callback) {
        Optional<CardPayment> found = payments.findByBankMerchantIdAndStanAndPspTimestamp(callback.merchantId(),
                callback.stan(), callback.pspTimestamp());
        if (found.isEmpty()) {
            log.warn("Callback for unknown payment: merchant {}, stan {}", callback.merchantId(), callback.stan());
            return Optional.empty();
        }
        CardPayment payment = found.get();
        if (payment.getStatus().isFinal()) {
            // Vec zatvoren (ponovljen callback): ne zovemo banku bez potrebe.
            return Optional.of(PaymentResultService.Result.DUPLICATE);
        }

        BankPaymentResult verified;
        try {
            // Nasi sacuvani podaci, ne oni iz callback-a: pitamo banku za NAS pokusaj.
            verified = bankClient.status(payment.getBankMerchantId(), payment.getStan(), payment.getPspTimestamp());
        } catch (RestClientException e) {
            log.warn("Status check after callback failed for attempt {} (stan {}): {}", payment.getAttemptId(),
                    payment.getStan(), e.getClass().getSimpleName());
            throw new BankUnavailable(e);
        }
        if (!Objects.equals(verified.status(), callback.status())) {
            log.warn("Callback says {} but bank status says {} for attempt {} (stan {})", callback.status(),
                    verified.status(), payment.getAttemptId(), payment.getStan());
        }
        return Optional.of(resultService.apply(payment.getAttemptId(), verified));
    }
}
