package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;

import java.util.EnumSet;
import java.util.Set;

/**
 * The one place that changes the status of an order after it is created, so every change leaves a trail and an
 * extension never stays PENDING once its order is over: that would block every later extension of the session.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStatusService {

    /** The order ended without giving the driver what was ordered. */
    private static final Set<OrderStatus> NOT_FULFILLED =
            EnumSet.of(OrderStatus.FAILED, OrderStatus.EXPIRED, OrderStatus.REFUND_REQUIRED);

    private final StatusHistoryService statusHistoryService;
    private final ExtensionRepository extensions;

    @Transactional(propagation = Propagation.MANDATORY)
    public void change(ParkingOrder order, OrderStatus to, StatusReasons reason) {
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), order.getStatus(), to, reason);
        order.setStatus(to);
        if (order.getType() == OrderType.EXTENSION && NOT_FULFILLED.contains(to)) {
            rejectExtension(order, reason);
        }
    }

    /**
     * Placanje je proslo, ali vozac nije dobio ono sto je platio: novac treba vratiti. Pamte se ID-jevi bas tog
     * placanja (iz webhook-a), jer po njima RefundJob trazi povracaj od PSP-a.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireRefund(ParkingOrder order, PspEvent event, StatusReasons reason) {
        log.warn("Order {} was paid but cannot be fulfilled ({}), refund required", order.getId(), reason);
        if (order.getPspPaymentId() != null && !order.getPspPaymentId().equals(event.paymentId())) {
            // Vraca se ono sto je naplaceno: placanje iz dogadjaja, ne ono koje je porudzbina ocekivala.
            log.warn("Order {} expected payment {}, refunding charged payment {}", order.getId(),
                    order.getPspPaymentId(), event.paymentId());
        }
        order.setPspPaymentId(event.paymentId());
        order.setGlobalTransactionId(event.globalTransactionId());
        order.setRefundAttempts(0);
        order.setRefundNextAttemptAt(null);
        change(order, OrderStatus.REFUND_REQUIRED, reason);
    }

    private void rejectExtension(ParkingOrder order, StatusReasons reason) {
        extensions.findByOrderId(order.getId())
                .filter(extension -> extension.getStatus() == ExtensionStatus.PENDING)
                .ifPresent(extension -> {
                    statusHistoryService.recordPaymentStatusChange(StatusEntityType.EXTENSION, extension.getId(),
                            extension.getStatus(), ExtensionStatus.REJECTED, reason);
                    extension.setStatus(ExtensionStatus.REJECTED);
                });
    }
}
