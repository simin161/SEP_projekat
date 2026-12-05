package rs.sep.parking.handlers;

import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderType;

public interface OrderPaymentHandler {

    OrderType type();

    void onSucceeded(ParkingOrder order, PspEvent event);

    void onFailed(ParkingOrder order, PspEvent event);

    void onExpired(ParkingOrder order, PspEvent event);
}
