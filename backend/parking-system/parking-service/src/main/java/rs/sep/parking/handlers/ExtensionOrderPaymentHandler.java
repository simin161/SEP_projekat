package rs.sep.parking.handlers;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.components.PaymentMatcher;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.service.OrderStatusService;
import rs.sep.parking.service.StatusHistoryService;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** The end of a session moves only here, after the PSP confirmed the payment of the extension. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtensionOrderPaymentHandler implements OrderPaymentHandler {

    private final PaymentMatcher paymentMatcher;
    private final OrderStatusService orderStatusService;
    private final StatusHistoryService statusHistoryService;
    private final ExtensionRepository extensions;
    private final ParkingSessionRepository sessions;
    private final Clock clock;

    @Override
    public OrderType type() {
        return OrderType.EXTENSION;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSucceeded(ParkingOrder order, PspEvent event) {
        OrderStatus status = order.getStatus();
        if (status == OrderStatus.EXPIRED || status == OrderStatus.FAILED) {
            orderStatusService.requireRefund(order, event, StatusReasons.LATE_PAYMENT);
            return;
        }
        if (status != OrderStatus.PENDING_PAYMENT) {
            log.info("Order {} is already {}, ignoring payment {}", order.getId(), status, event.paymentId());
            return;
        }

        Optional<StatusReasons> mismatch = paymentMatcher.mismatchReason(order, event);
        if (mismatch.isPresent()) {
            orderStatusService.requireRefund(order, event, mismatch.get());
            return;
        }

        UUID sessionId = order.getSession().getId();
        ParkingSession session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new IllegalStateException("Session " + sessionId + " of order " + order.getId()
                        + " not found"));
        if (session.getStatus() != SessionStatus.ACTIVE || !session.getEndAt().isAfter(clock.instant())) {
            orderStatusService.requireRefund(order, event, StatusReasons.SESSION_ENDED);
            return;
        }

        apply(order, event, session);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onFailed(ParkingOrder order, PspEvent event) {
        endPendingOrder(order, event, OrderStatus.FAILED, StatusReasons.PSP_PAYMENT_FAILED);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onExpired(ParkingOrder order, PspEvent event) {
        endPendingOrder(order, event, OrderStatus.EXPIRED, StatusReasons.PSP_PAYMENT_EXPIRED);
    }

    private void apply(ParkingOrder order, PspEvent event, ParkingSession session) {
        Extension extension = extensions.findByOrderId(order.getId())
                .orElseThrow(() -> new IllegalStateException("Order " + order.getId() + " has no extension"));

        // Counted from the old end, so the driver gets every paid minute however long the payment took.
        session.setEndAt(extension.getPreviousEndAt().plus(Duration.ofMinutes(extension.getDurationMin())));
        session.setExtensionsCount(session.getExtensionsCount() + 1);

        statusHistoryService.recordPaymentStatusChange(StatusEntityType.EXTENSION, extension.getId(),
                extension.getStatus(), ExtensionStatus.APPLIED, StatusReasons.PAYMENT_CONFIRMED);
        extension.setStatus(ExtensionStatus.APPLIED);

        order.setGlobalTransactionId(event.globalTransactionId());
        if (order.getPspPaymentId() == null) {
            // The PSP's answer to starting the payment may have been lost; the webhook still names the payment.
            order.setPspPaymentId(event.paymentId());
        }
        orderStatusService.change(order, OrderStatus.PAID, StatusReasons.PAYMENT_CONFIRMED);
        orderStatusService.change(order, OrderStatus.COMPLETED, StatusReasons.SESSION_EXTENDED);
        log.info("Session {} extended to {}", session.getId(), session.getEndAt());
    }

    private void endPendingOrder(ParkingOrder order, PspEvent event, OrderStatus to, StatusReasons reason) {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info("Order {} is {}, ignoring {} for payment {}", order.getId(), order.getStatus(),
                    event.type().wire(), event.paymentId());
            return;
        }
        orderStatusService.change(order, to, reason);
    }
}
