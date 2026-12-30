package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.PaymentStartResponse;
import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final Instant CREATED_AT = Instant.parse("2026-11-24T19:30:00Z");
    private static final Instant EXPIRES_AT = CREATED_AT.plusSeconds(900);           // 19:45
    private static final Instant NOW = Instant.parse("2026-11-24T19:35:00Z");        // inside the window

    @Mock
    ParkingOrderRepository parkingOrderRepository;

    @Mock
    PspClient pspClient;

    @Mock
    PlatformTransactionManager transactionManager;

    @Mock
    StatusHistoryService statusHistoryService;

    @Mock
    ExtensionRepository extensions;

    PaymentService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(NOW);
    }

    private PaymentService serviceAt(Instant now) {
        return new PaymentService(parkingOrderRepository, pspClient, new TransactionTemplate(transactionManager),
                new OrderStatusService(statusHistoryService, extensions), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void startsPaymentWithOrderDataAndStoresPaymentId() {
        givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));
        given(pspClient.createPayment(any())).willReturn(pspPayment());

        PaymentStartResponse response = service.start(ANA, ORDER_ID);

        verify(pspClient).createPayment(new CreatePaymentRequest("o-1", "100.00", "RSD", CREATED_AT));
        verify(parkingOrderRepository).attachPaymentId(ORDER_ID, "p-1");
        assertThat(response).isEqualTo(new PaymentStartResponse("p-1", "https://psp.test/checkout/p-1"));
    }

    @Test
    void amountIsSentWithTwoDecimals() {
        givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("40"));
        given(pspClient.createPayment(any())).willReturn(pspPayment());

        service.start(ANA, ORDER_ID);

        verify(pspClient).createPayment(new CreatePaymentRequest("o-1", "40.00", "RSD", CREATED_AT));
    }

    @Test
    void pspIsCalledWithNoDatabaseTransactionOpen() {
        givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));
        given(pspClient.createPayment(any())).willReturn(pspPayment());

        service.start(ANA, ORDER_ID);

        InOrder order = inOrder(transactionManager, parkingOrderRepository, pspClient);
        order.verify(transactionManager).getTransaction(any());
        order.verify(parkingOrderRepository).findByIdAndUserId(ORDER_ID, ANA);
        order.verify(transactionManager).commit(any());
        order.verify(pspClient).createPayment(any());
        order.verify(transactionManager).getTransaction(any());
        order.verify(parkingOrderRepository).attachPaymentId(ORDER_ID, "p-1");
        order.verify(transactionManager).commit(any());
    }

    @Test
    void someoneElsesOrderIsNotFound() {
        given(parkingOrderRepository.findByIdAndUserId(ORDER_ID, ANA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.start(ANA, ORDER_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Order not found");

        verifyNoInteractions(pspClient);
    }

    @Test
    void orderNoLongerPendingIsConflict() {
        givenOrder(OrderStatus.PAID, new BigDecimal("100.00"));

        assertThatThrownBy(() -> service.start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage("Order is not waiting for payment.");

        verifyNoInteractions(pspClient, statusHistoryService);
        verify(parkingOrderRepository, never()).attachPaymentId(any(), anyString());
    }

    @Test
    void orderPastItsPaymentWindowExpiresAndIsConflict() {
        ParkingOrder order = givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));

        assertThatThrownBy(() -> serviceAt(Instant.parse("2026-11-24T20:00:00Z")).start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage("Payment window for this order has expired.");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(),
                OrderStatus.PENDING_PAYMENT, OrderStatus.EXPIRED, StatusReasons.PAYMENT_WINDOW_ELAPSED);
        verifyNoInteractions(pspClient);
        verify(parkingOrderRepository, never()).attachPaymentId(any(), anyString());
    }

    @Test
    void extensionOrderPastItsPaymentWindowAlsoClosesItsExtension() {
        ParkingOrder order = givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));
        order.setType(OrderType.EXTENSION);
        Extension extension = Extension.builder().order(order).build();
        given(extensions.findByOrderId(order.getId())).willReturn(Optional.of(extension));

        assertThatThrownBy(() -> serviceAt(Instant.parse("2026-11-24T20:00:00Z")).start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.REJECTED);
    }

    @Test
    void orderWithStartedPaymentIsLeftForThePspToDecideAfterTheWindow() {
        // The driver may have paid while the webhook got lost; EXPIRED would hide the order from ReconciliationJob.
        ParkingOrder order = givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));
        order.setPspPaymentId("p-1");

        assertThatThrownBy(() -> serviceAt(EXPIRES_AT).start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage("Payment window for this order has expired.");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(pspClient, statusHistoryService);
    }

    @Test
    void orderAtItsExpiryMomentIsExpired() {
        ParkingOrder order = givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));

        assertThatThrownBy(() -> serviceAt(EXPIRES_AT).start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        verifyNoInteractions(pspClient);
    }

    @Test
    void expiryIsCommittedEvenThoughTheRequestFails() {
        givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));

        assertThatThrownBy(() -> serviceAt(EXPIRES_AT).start(ANA, ORDER_ID))
                .isInstanceOf(DuplicateFoundException.class);

        verify(transactionManager).commit(any());
        verify(transactionManager, never()).rollback(any());
    }

    @Test
    void pspOutageStoresNothingAndLeavesOrderPending() {
        ParkingOrder order = givenOrder(OrderStatus.PENDING_PAYMENT, new BigDecimal("100.00"));
        given(pspClient.createPayment(any())).willThrow(new PspUnavailableException("PSP is not reachable"));

        assertThatThrownBy(() -> service.start(ANA, ORDER_ID)).isInstanceOf(PspUnavailableException.class);

        verify(parkingOrderRepository, never()).attachPaymentId(any(), anyString());
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    private ParkingOrder givenOrder(OrderStatus status, BigDecimal amount) {
        ParkingOrder order = ParkingOrder.builder()
                .userId(ANA)
                .type(OrderType.INITIAL)
                .status(status)
                .durationMin(60)
                .amount(amount)
                .currency("RSD")
                .merchantOrderId("o-1")
                .expiresAt(EXPIRES_AT)
                .createdAt(CREATED_AT)
                .build();
        given(parkingOrderRepository.findByIdAndUserId(ORDER_ID, ANA)).willReturn(Optional.of(order));
        return order;
    }

    private static CreatePaymentResponse pspPayment() {
        return new CreatePaymentResponse("p-1", "https://psp.test/checkout/p-1", Instant.parse("2026-11-24T19:45:00Z"));
    }
}
