package rs.sep.parking.common.components;

import org.springframework.stereotype.Component;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;

import java.util.Optional;

@Component
public class PaymentMatcher {

    public Optional<StatusReasons> mismatchReason(ParkingOrder order, PspEvent event) {
        if (event.amount() == null || order.getAmount().compareTo(event.amount()) != 0) {
            return Optional.of(StatusReasons.AMOUNT_MISMATCH);
        }
        if (!order.getCurrency().equals(event.currency())) {
            return Optional.of(StatusReasons.CURRENCY_MISMATCH);
        }
        if (order.getPspPaymentId() != null && !order.getPspPaymentId().equals(event.paymentId())) {
            return Optional.of(StatusReasons.PAYMENT_ID_MISMATCH);
        }
        return Optional.empty();
    }
}
