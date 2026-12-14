package rs.sep.parking.handlers;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.components.PaymentMatcher;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.service.SessionActivatorService;
import rs.sep.parking.service.StatusHistoryService;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InitialOrderPaymentHandler implements OrderPaymentHandler {

    private final PaymentMatcher paymentMatcher;
    private final SessionActivatorService sessionActivatorService;
    private final StatusHistoryService statusHistoryService;
    private final VehicleRepository vehicleRepository;
    private final ParkingSessionRepository parkingSessionRepository;
    private final Clock clock;

    @Override
    public OrderType type() {
        return OrderType.INITIAL;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSucceeded(ParkingOrder order, PspEvent event) {
        OrderStatus status = order.getStatus();
        if (status == OrderStatus.COMPLETED || status == OrderStatus.REFUND_REQUIRED) {
            log.info("Order {} is already {}, ignoring payment {}", order.getId(), status, event.paymentId());
            return;
        }
        if (status == OrderStatus.EXPIRED || status == OrderStatus.FAILED) {
            requireRefund(order, event, StatusReasons.LATE_PAYMENT);
            return;
        }
        if (status != OrderStatus.PENDING_PAYMENT) {
            log.warn("Order {} is {}, ignoring payment {}", order.getId(), status, event.paymentId());
            return;
        }

        Optional<StatusReasons> mismatch = paymentMatcher.mismatchReason(order, event);
        if (mismatch.isPresent()) {
            requireRefund(order, event, mismatch.get());
            return;
        }

        // Locking the vehicle row serializes two activations of the same vehicle,
        // so the second one sees the session the first one just created.
        UUID vehicleId = order.getVehicle().getId();
        vehicleRepository.findByIdForUpdate(vehicleId)
                .orElseThrow(() -> new IllegalStateException("Vehicle " + vehicleId + " of order "
                        + order.getId() + " not found"));
        if (parkingSessionRepository.existsActiveForVehicle(vehicleId, clock.instant())) {
            requireRefund(order, event, StatusReasons.VEHICLE_ALREADY_ACTIVE);
            return;
        }

        sessionActivatorService.activate(order, event);
        changeStatus(order, OrderStatus.PAID, StatusReasons.PAYMENT_CONFIRMED);
        changeStatus(order, OrderStatus.COMPLETED, StatusReasons.SESSION_ACTIVATED);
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

    private void endPendingOrder(ParkingOrder order, PspEvent event, OrderStatus to, StatusReasons reason) {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info("Order {} is {}, ignoring {} for payment {}", order.getId(), order.getStatus(),
                    event.type().wire(), event.paymentId());
            return;
        }
        changeStatus(order, to, reason);
    }

    /**
     * Placanje je proslo, ali se sesija ne aktivira: novac treba vratiti. Pamte se ID-jevi bas tog
     * placanja (iz webhook-a), jer po njima RefundJob trazi povracaj od PSP-a.
     */
    private void requireRefund(ParkingOrder order, PspEvent event, StatusReasons reason) {
        log.warn("Order {} was paid but cannot be activated ({}), refund required", order.getId(), reason);
        if (order.getPspPaymentId() != null && !order.getPspPaymentId().equals(event.paymentId())) {
            // Vraca se ono sto je naplaceno: placanje iz dogadjaja, ne ono koje je porudzbina ocekivala.
            log.warn("Order {} expected payment {}, refunding charged payment {}", order.getId(),
                    order.getPspPaymentId(), event.paymentId());
        }
        order.setPspPaymentId(event.paymentId());
        order.setGlobalTransactionId(event.globalTransactionId());
        order.setRefundAttempts(0);
        order.setRefundNextAttemptAt(null);
        changeStatus(order, OrderStatus.REFUND_REQUIRED, reason);
    }

    private void changeStatus(ParkingOrder order, OrderStatus to, StatusReasons reason) {
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), order.getStatus(), to, reason);
        order.setStatus(to);
    }
}
