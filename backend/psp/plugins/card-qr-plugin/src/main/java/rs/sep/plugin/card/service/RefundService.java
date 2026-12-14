package rs.sep.plugin.card.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankRefundResult;
import rs.sep.plugin.card.dto.RefundRequest;
import rs.sep.plugin.card.dto.RefundResponse;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.CardRefund;
import rs.sep.plugin.card.repository.CardPaymentRepository;
import rs.sep.plugin.card.repository.CardRefundRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * POST /api/v1/refunds: vrati novac za uspesan pokusaj (kartica ili QR, ista banka).
 *
 * <p>Isti obrazac kao AttemptService: kratke transakcije, a poziv banci je izmedju njih, van transakcije.
 * <ol>
 *   <li>pokusaj mora biti SUCCEEDED; upisi PENDING refundaciju ili nadji postojecu;</li>
 *   <li>ako je vec SUCCEEDED, samo je vrati (ponovljen zahtev ne ide u banku);</li>
 *   <li>pozovi banku; ona je idempotentna po placanju, pa ponovljen poziv ne vraca novac dvaput;</li>
 *   <li>upisi ishod: SUCCEEDED, FAILED (banka: nema sta da se vrati) ili ostavi PENDING (banka ne odgovara).</li>
 * </ol>
 */
@Slf4j
@Service
public class RefundService {

    private final CardPaymentRepository payments;
    private final CardRefundRepository refunds;
    private final BankClient bankClient;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RefundService(CardPaymentRepository payments, CardRefundRepository refunds, BankClient bankClient,
                         PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.refunds = refunds;
        this.bankClient = bankClient;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public RefundResponse refund(RefundRequest request) {
        UUID attemptId = request.attemptId();
        CardPayment payment = payments.findById(attemptId).orElseThrow(RefundException.NotFound::new);
        if (payment.getStatus() != CardPaymentStatus.SUCCEEDED) {
            throw new RefundException.NotRefundable();
        }

        // 1-2. Jedan red po pokusaju. Ako je vec vracen, banka se ne zove ponovo.
        tx.executeWithoutResult(status -> refunds.insertIfAbsent(attemptId, request.refundId(), clock.instant()));
        CardRefund refund = load(attemptId);
        if (refund.getStatus() == CardRefund.Status.SUCCEEDED) {
            return toResponse(refund);
        }

        // 3. Banka, van transakcije.
        BankRefundResult result;
        try {
            result = bankClient.refund(payment.getBankMerchantId(), payment.getStan(), payment.getPspTimestamp());
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Conflict e) {
            log.warn("Bank has nothing to refund for attempt {} (stan {}): {}", attemptId, payment.getStan(),
                    e.getStatusCode().value());
            tx.executeWithoutResult(status -> refunds.markFailed(attemptId, clock.instant()));
            throw new RefundException.NotRefundable();
        } catch (RestClientException e) {
            // Ishod nepoznat (mozda je banka vratila, a odgovor se izgubio). Red ostaje PENDING; ponovljen
            // zahtev ponovo pita banku, a ona za vec vraceno placanje vrati postojecu refundaciju.
            log.warn("Bank refund call failed for attempt {} (stan {}): {}", attemptId, payment.getStan(),
                    e.getClass().getSimpleName());
            throw new RefundException.BankUnavailable(e);
        }

        // 4. Ishod.
        Instant now = clock.instant();
        tx.executeWithoutResult(status -> refunds.markSucceeded(attemptId, result.amount(), result.currency(),
                result.globalTransactionId(), result.refundedAt(), now));
        log.info("Attempt {} (stan {}) refunded: {} {}", attemptId, payment.getStan(), result.amount(),
                result.currency());
        return toResponse(load(attemptId));
    }

    private CardRefund load(UUID attemptId) {
        return refunds.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("Refund of attempt " + attemptId + " disappeared"));
    }

    static RefundResponse toResponse(CardRefund refund) {
        return new RefundResponse(refund.getRefundId(), refund.getAttemptId(), refund.getStatus().name(),
                refund.getAmount(), refund.getCurrency(), refund.getGlobalTransactionId(), refund.getRefundedAt());
    }
}
