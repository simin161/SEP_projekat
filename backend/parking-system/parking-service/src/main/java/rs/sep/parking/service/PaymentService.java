package rs.sep.parking.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.dto.PaymentStartResponse;
import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.math.RoundingMode;
import java.util.UUID;

@Service
public class PaymentService {

    static final String NOT_PENDING = "Order is not waiting for payment.";

    private final ParkingOrderRepository parkingOrderRepository;
    private final PspClient pspClient;
    private final TransactionTemplate transaction;

    public PaymentService(ParkingOrderRepository parkingOrderRepository, PspClient pspClient,
                          TransactionTemplate transaction) {
        this.parkingOrderRepository = parkingOrderRepository;
        this.pspClient = pspClient;
        this.transaction = transaction;
    }

    public PaymentStartResponse start(UUID userId, UUID orderId) {
        ParkingOrder order = transaction.execute(tx -> {
            ParkingOrder found = parkingOrderRepository.findByIdAndUserId(orderId, userId)
                    .orElseThrow(() -> new NotFoundException("Order"));
            if (found.getStatus() != OrderStatus.PENDING_PAYMENT) {
                throw new DuplicateFoundException(NOT_PENDING);
            }
            return found;
        });

        CreatePaymentResponse payment = pspClient.createPayment(new CreatePaymentRequest(
                order.getMerchantOrderId(),
                order.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                order.getCurrency(),
                order.getCreatedAt()));

        transaction.executeWithoutResult(tx -> parkingOrderRepository.attachPaymentId(orderId, payment.paymentId()));

        return new PaymentStartResponse(payment.paymentId(), payment.checkoutUrl());
    }
}
