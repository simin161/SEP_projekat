package rs.sep.parking.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PaymentStatusResponse;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Asks the PSP how the payment of every order that still waits for a result has ended, so parking does not
 * depend on the webhook or on the driver coming back (spec, special cases 2 and 5).
 *
 * <p>The PSP is called outside a transaction. Its answer goes through {@link WebhookService}, so an order ends
 * the same way whether the webhook or this job brings the result, and whichever comes second changes nothing.
 */
@Slf4j
@Service
public class ReconciliationJob {

    static final int BATCH_SIZE = 20;
    /** The webhook normally arrives first; younger orders are left to it. */
    static final Duration MIN_AGE = Duration.ofMinutes(1);
    /** Also keeps another instance of the service from taking the same order while it is being checked. */
    static final Duration RECHECK_AFTER = Duration.ofMinutes(1);
    /** A payment found later than this after its deadline is refunded: the driver no longer waits for parking. */
    static final Duration GRACE = Duration.ofMinutes(5);

    /** The PSP is taken as down after this many failures in a row; fewer may be about a single payment. */
    static final int MAX_FAILURES_IN_A_ROW = 3;

    private final ParkingOrderRepository orders;
    private final PspClient pspClient;
    private final WebhookService webhookService;
    private final StatusHistoryService statusHistoryService;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReconciliationJob(ParkingOrderRepository orders, PspClient pspClient, WebhookService webhookService,
                             StatusHistoryService statusHistoryService, PlatformTransactionManager transactionManager,
                             Clock clock) {
        this.orders = orders;
        this.pspClient = pspClient;
        this.webhookService = webhookService;
        this.statusHistoryService = statusHistoryService;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${sep.reconciliation.interval:30s}",
            initialDelayString = "${sep.reconciliation.initial-delay:10s}")
    public void run() {
        // Taken orders become due only after "now", so the loop ends once each due order was checked.
        Instant now = clock.instant();
        int failuresInARow = 0;
        List<UUID> due = takeDue(now);
        while (!due.isEmpty()) {
            for (UUID id : due) {
                try {
                    reconcile(id);
                    failuresInARow = 0;
                } catch (PspUnavailableException e) {
                    log.warn("Order {} not reconciled, PSP is unavailable: {}", id, e.getMessage());
                    if (++failuresInARow == MAX_FAILURES_IN_A_ROW) {
                        return;
                    }
                } catch (RuntimeException e) {
                    log.error("Reconciliation of order {} failed", id, e);
                }
            }
            due = takeDue(now);
        }
    }

    private List<UUID> takeDue(Instant now) {
        return tx.execute(status -> {
            List<UUID> ids = orders.lockDuePspChecks(now.minus(MIN_AGE), now, BATCH_SIZE);
            if (!ids.isEmpty()) {
                orders.postponePspChecks(ids, now.plus(RECHECK_AFTER));
            }
            return ids;
        });
    }

    private void reconcile(UUID orderId) {
        ParkingOrder order = orders.findById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return;
        }
        Optional<PaymentStatusResponse> payment = pspClient.findPayment(order.getMerchantOrderId());
        if (payment.isEmpty()) {
            handleUnknownPayment(order);
            return;
        }
        apply(order, payment.get());
    }

    private void apply(ParkingOrder order, PaymentStatusResponse payment) {
        switch (payment.status()) {
            case "SUCCEEDED" -> tx.executeWithoutResult(status -> {
                if (isPastGrace(payment.expiresAt())) {
                    // An expired order that turns out to be paid is refunded as a late payment.
                    expire(order.getMerchantOrderId());
                }
                webhookService.handle(event(payment, PspEventType.PAYMENT_SUCCEEDED));
            });
            case "FAILED" -> webhookService.handle(event(payment, PspEventType.PAYMENT_FAILED));
            case "EXPIRED" -> webhookService.handle(event(payment, PspEventType.PAYMENT_EXPIRED));
            case "PENDING" -> log.debug("Payment {} of order {} is still pending", payment.paymentId(), order.getId());
            default -> log.warn("Payment {} of order {} has unknown status {}", payment.paymentId(), order.getId(),
                    payment.status());
        }
    }

    private void handleUnknownPayment(ParkingOrder order) {
        if (order.getPspPaymentId() != null) {
            log.error("PSP does not know payment {} of order {}", order.getPspPaymentId(), order.getId());
            return;
        }
        if (isPastGrace(order.getExpiresAt())) {
            tx.executeWithoutResult(status -> expire(order.getMerchantOrderId()));
        }
    }

    private boolean isPastGrace(Instant deadline) {
        return clock.instant().isAfter(deadline.plus(GRACE));
    }

    private void expire(String merchantOrderId) {
        // Locked like in the webhook, which may have settled the order since the PSP was asked.
        ParkingOrder order = orders.findLockedByMerchantOrderId(merchantOrderId).orElseThrow();
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return;
        }
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), order.getStatus(),
                OrderStatus.EXPIRED, StatusReasons.PAYMENT_WINDOW_ELAPSED);
        order.setStatus(OrderStatus.EXPIRED);
    }

    private PspEvent event(PaymentStatusResponse payment, PspEventType type) {
        // A fixed id per payment and result: the webhook inbox ignores the same result found twice.
        String eventId = "reconcile:" + payment.paymentId() + ":" + payment.status();
        return new PspEvent(eventId, type, payment.paymentId(), payment.merchantOrderId(), payment.amount(),
                payment.currency(), payment.globalTransactionId(), clock.instant());
    }
}
