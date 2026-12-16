package rs.sep.parking.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.PaymentStartResponse;
import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.math.RoundingMode;
import java.time.Clock;
import java.util.UUID;

@Service
public class PaymentService {

    static final String NOT_PENDING = "Order is not waiting for payment.";
    static final String WINDOW_ELAPSED = "Payment window for this order has expired.";

    private final ParkingOrderRepository parkingOrderRepository;
    private final PspClient pspClient;
    private final TransactionTemplate transaction;
    private final StatusHistoryService statusHistoryService;
    private final Clock clock;

    public PaymentService(ParkingOrderRepository parkingOrderRepository, PspClient pspClient,
                          TransactionTemplate transaction, StatusHistoryService statusHistoryService, Clock clock) {
        this.parkingOrderRepository = parkingOrderRepository;
        this.pspClient = pspClient;
        this.transaction = transaction;
        this.statusHistoryService = statusHistoryService;
        this.clock = clock;
    }

    public PaymentStartResponse start(UUID userId, UUID orderId) {
        ParkingOrder order = transaction.execute(tx -> {
            ParkingOrder found = parkingOrderRepository.findByIdAndUserId(orderId, userId)
                    .orElseThrow(() -> new NotFoundException("Order"));
            if (found.getStatus() != OrderStatus.PENDING_PAYMENT) {
                throw new DuplicateFoundException(NOT_PENDING);
            }
            if (!found.getExpiresAt().isAfter(clock.instant())) {
                if (found.getPspPaymentId() != null) {
                    // A payment was started, so the driver may have paid. Only the PSP knows how it ended:
                    // the webhook or ReconciliationJob closes the order.
                    throw new DuplicateFoundException(WINDOW_ELAPSED);
                }
                // Returned rather than thrown, so the transaction commits the EXPIRED status.
                statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, found.getId(),
                        found.getStatus(), OrderStatus.EXPIRED, StatusReasons.PAYMENT_WINDOW_ELAPSED);
                found.setStatus(OrderStatus.EXPIRED);
            }
            return found;
        });
        if (order.getStatus() == OrderStatus.EXPIRED) {
            throw new DuplicateFoundException(WINDOW_ELAPSED);
        }

        CreatePaymentResponse payment = pspClient.createPayment(new CreatePaymentRequest(
                order.getMerchantOrderId(),
                order.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                order.getCurrency(),
                order.getCreatedAt()));

        transaction.executeWithoutResult(tx -> parkingOrderRepository.attachPaymentId(orderId, payment.paymentId()));

        return new PaymentStartResponse(payment.paymentId(), payment.checkoutUrl());
    }
}
