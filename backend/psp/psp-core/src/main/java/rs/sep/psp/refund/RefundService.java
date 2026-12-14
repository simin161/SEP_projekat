package rs.sep.psp.refund;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;
import rs.sep.psp.repository.PaymentRepository;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Refundacija placanja na zahtev prodavca (spec: kupac je platio, a sesija se nije aktivirala ili produzila;
 * novac se vraca istim nacinom placanja, dakle kroz plug-in koji je naplatio).
 *
 * <ol>
 *   <li>placanje mora pripadati prodavcu i porudzbini; mora imati bar jedan uspesan pokusaj;</li>
 *   <li>upisi PENDING refundaciju ili nastavi postojecu; ako je vec SUCCEEDED, samo je vrati;</li>
 *   <li>za svaki uspesan pokusaj pozovi njegov plug-in (van transakcije; plug-in i banka su idempotentni);</li>
 *   <li>svi vraceni -> SUCCEEDED; plug-in kaze "nema sta" -> FAILED; plug-in ne odgovara -> ostaje PENDING.</li>
 * </ol>
 */
@Slf4j
@Service
public class RefundService {

    private final PaymentRepository payments;
    private final PaymentRefundRepository refunds;
    private final PluginRefundClient pluginClient;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RefundService(PaymentRepository payments, PaymentRefundRepository refunds,
                         PluginRefundClient pluginClient, PlatformTransactionManager transactionManager,
                         Clock clock) {
        this.payments = payments;
        this.refunds = refunds;
        this.pluginClient = pluginClient;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public MerchantRefundResponse refund(Merchant merchant, MerchantRefundRequest request) {
        Payment payment = findPayment(merchant, request);
        List<RefundTarget> targets = refunds.findSucceededAttempts(payment.getId());
        if (targets.isEmpty()) {
            throw new RefundException.NotRefundable();
        }

        tx.executeWithoutResult(status -> refunds.insertIfAbsent(UUID.randomUUID(), payment.getId(), clock.instant()));
        PaymentRefund refund = load(payment.getId());
        if (refund.getStatus() == PaymentRefund.Status.SUCCEEDED) {
            return toResponse(payment, refund);
        }

        for (RefundTarget target : targets) {
            refundAttempt(refund, target);
        }

        tx.executeWithoutResult(status -> refunds.markSucceeded(refund.getId(), clock.instant()));
        log.info("Payment {} (order {}) refunded, {} attempt(s)", payment.getId(), payment.getMerchantOrderId(),
                targets.size());
        return toResponse(payment, load(payment.getId()));
    }

    private void refundAttempt(PaymentRefund refund, RefundTarget target) {
        PluginRefundClient.Response response;
        try {
            response = pluginClient.refund(target.pluginBaseUrl(),
                    new PluginRefundClient.Request(refund.getId(), target.attemptId()));
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Conflict e) {
            // Mi mislimo da je pokusaj naplacen, plug-in/banka kazu da nije. Ne pokusava se dalje sam od sebe.
            log.error("Plugin has nothing to refund for attempt {} (refund {}): {}", target.attemptId(),
                    refund.getId(), e.getStatusCode().value());
            tx.executeWithoutResult(status -> refunds.markFailed(refund.getId(), clock.instant()));
            throw new RefundException.NotRefundable();
        } catch (RestClientException e) {
            log.warn("Plugin refund call failed for attempt {} (refund {}): {}", target.attemptId(), refund.getId(),
                    e.getClass().getSimpleName());
            throw new RefundException.Unavailable(e);
        }
        if (!"SUCCEEDED".equals(response.status())) {
            throw new RefundException.Unavailable(null);
        }
    }

    /** Ista greska (404) i za tudje i za nepostojece placanje: prodavac ne sazna nista o tudjim placanjima. */
    private Payment findPayment(Merchant merchant, MerchantRefundRequest request) {
        UUID paymentId;
        try {
            paymentId = UUID.fromString(request.paymentId());
        } catch (IllegalArgumentException e) {
            throw new RefundException.NotFound();
        }
        return payments.findWithMerchant(paymentId)
                .filter(p -> p.getMerchant().getId().equals(merchant.getId()))
                .filter(p -> p.getMerchantOrderId().equals(request.merchantOrderId()))
                .orElseThrow(RefundException.NotFound::new);
    }

    private PaymentRefund load(UUID paymentId) {
        return refunds.findByPaymentId(paymentId)
                .orElseThrow(() -> new IllegalStateException("Refund of payment " + paymentId + " disappeared"));
    }

    private static MerchantRefundResponse toResponse(Payment payment, PaymentRefund refund) {
        return new MerchantRefundResponse(refund.getId().toString(), payment.getId().toString(),
                payment.getMerchantOrderId(), refund.getStatus().name(), payment.getAmount(), payment.getCurrency(),
                refund.getRefundedAt());
    }
}
