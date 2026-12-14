package rs.sep.parking.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.RefundRequest;
import rs.sep.parking.dto.psp.RefundResponse;
import rs.sep.parking.exceptions.PspRefundRejectedException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Refundacija (spec: kupac je platio, a sesija se nije aktivirala ili produzila). Porudzbina u statusu
 * REFUND_REQUIRED se ovde salje PSP-u, a on vraca novac istim nacinom placanja.
 *
 * <p>Svaki krug:
 * <ol>
 *   <li>kratka transakcija: uzme do {@value #BATCH_SIZE} porudzbina kojima je doslo vreme i "zakupi" ih;</li>
 *   <li>za svaku, van transakcije, pozove PSP (PSP, plug-in i banka su idempotentni, pa je ponavljanje bezbedno);</li>
 *   <li>uspeh -> REFUNDED (+ red u status_change); greska -> novi pokusaj kasnije, sa sve duzim razmakom.</li>
 * </ol>
 */
@Slf4j
@Service
public class RefundJob {

    static final int BATCH_SIZE = 10;
    /** Koliko dugo je uzeta porudzbina "zauzeta"; duze od najduzeg poziva PSP-u. */
    static final Duration LEASE = Duration.ofMinutes(2);
    static final Duration FIRST_RETRY = Duration.ofMinutes(1);
    static final Duration MAX_RETRY = Duration.ofHours(1);
    /** PSP kaze da nema sta da se vrati: ponavljanje retko, dok neko ne pogleda porudzbinu. */
    static final Duration REJECTED_RETRY = Duration.ofHours(6);

    private final ParkingOrderRepository orders;
    private final PspClient pspClient;
    private final StatusHistoryService statusHistoryService;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RefundJob(ParkingOrderRepository orders, PspClient pspClient, StatusHistoryService statusHistoryService,
                     PlatformTransactionManager transactionManager, Clock clock) {
        this.orders = orders;
        this.pspClient = pspClient;
        this.statusHistoryService = statusHistoryService;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${sep.refund.interval:30s}", initialDelayString = "${sep.refund.initial-delay:10s}")
    public void run() {
        List<UUID> due = tx.execute(status -> {
            Instant now = clock.instant();
            List<UUID> ids = orders.lockDueRefunds(now, BATCH_SIZE);
            if (!ids.isEmpty()) {
                orders.leaseRefunds(ids, now.plus(LEASE));
            }
            return ids;
        });
        if (due == null) {
            return;
        }
        for (UUID id : due) {
            try {
                refund(id);
            } catch (RuntimeException e) {
                // Jedna losa porudzbina ne zaustavlja ostale; zakup istice, pa se ponovo pokusava.
                log.error("Refund of order {} failed unexpectedly", id, e);
            }
        }
    }

    void refund(UUID orderId) {
        ParkingOrder order = orders.findById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.REFUND_REQUIRED) {
            return;
        }
        if (order.getPspPaymentId() == null) {
            // Porudzbina iz vremena pre nego sto su se ID-jevi pamtili: PSP-u nemamo sta da posaljemo.
            log.error("Order {} needs a refund but has no PSP payment id", orderId);
            retryLater(orderId, REJECTED_RETRY);
            return;
        }

        RefundResponse response;
        try {
            response = pspClient.refund(new RefundRequest(order.getPspPaymentId(), order.getMerchantOrderId()));
        } catch (PspRefundRejectedException e) {
            log.error("PSP rejected refund of order {} (payment {}): {}", orderId, order.getPspPaymentId(),
                    e.getMessage());
            retryLater(orderId, REJECTED_RETRY);
            return;
        } catch (RuntimeException e) {
            Duration delay = backoff(order.getRefundAttempts() + 1);
            log.warn("Refund of order {} not done ({}), next try in {}", orderId, e.getClass().getSimpleName(), delay);
            retryLater(orderId, delay);
            return;
        }

        if (response == null || !"SUCCEEDED".equals(response.status())) {
            retryLater(orderId, backoff(order.getRefundAttempts() + 1));
            return;
        }
        tx.executeWithoutResult(status -> markRefunded(order.getMerchantOrderId()));
    }

    private void markRefunded(String merchantOrderId) {
        // Zakljucan red, kao kod webhook-a: status se menja samo iz REFUND_REQUIRED.
        ParkingOrder order = orders.findLockedByMerchantOrderId(merchantOrderId).orElseThrow();
        if (order.getStatus() != OrderStatus.REFUND_REQUIRED) {
            return;
        }
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), order.getStatus(),
                OrderStatus.REFUNDED, StatusReasons.REFUND_COMPLETED);
        order.setStatus(OrderStatus.REFUNDED);
        order.setRefundNextAttemptAt(null);
        log.info("Order {} refunded (payment {})", order.getId(), order.getPspPaymentId());
    }

    private void retryLater(UUID orderId, Duration delay) {
        tx.executeWithoutResult(status -> orders.findById(orderId).ifPresent(order -> {
            order.setRefundAttempts(order.getRefundAttempts() + 1);
            order.setRefundNextAttemptAt(clock.instant().plus(delay));
        }));
    }

    /** 1, 2, 4, 8... minuta, najvise sat vremena. */
    static Duration backoff(int attempt) {
        Duration delay = FIRST_RETRY.multipliedBy(1L << Math.min(Math.max(attempt - 1, 0), 10));
        return delay.compareTo(MAX_RETRY) > 0 ? MAX_RETRY : delay;
    }
}
