package rs.sep.parking.handlers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import rs.sep.parking.common.components.PaymentMatcher;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.service.OrderStatusService;
import rs.sep.parking.service.SessionActivatorService;
import rs.sep.parking.service.StatusHistoryService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;
import static rs.sep.parking.model.enums.OrderStatus.COMPLETED;
import static rs.sep.parking.model.enums.OrderStatus.EXPIRED;
import static rs.sep.parking.model.enums.OrderStatus.FAILED;
import static rs.sep.parking.model.enums.OrderStatus.PAID;
import static rs.sep.parking.model.enums.OrderStatus.PENDING_PAYMENT;
import static rs.sep.parking.model.enums.OrderStatus.REFUND_REQUIRED;

@ExtendWith(MockitoExtension.class)
class InitialOrderPaymentHandlerTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:30:00Z");
    private static final UUID VEHICLE_ID = UUID.randomUUID();

    @Mock
    SessionActivatorService sessionActivatorService;

    @Mock
    StatusHistoryService statusHistoryService;

    @Mock
    VehicleRepository vehicleRepository;

    @Mock
    ParkingSessionRepository parkingSessionRepository;

    InitialOrderPaymentHandler handler;

    private final Vehicle vehicle = mock(Vehicle.class, withSettings().strictness(Strictness.LENIENT));

    @BeforeEach
    void setUp() {
        handler = new InitialOrderPaymentHandler(new PaymentMatcher(), sessionActivatorService,
                new OrderStatusService(statusHistoryService, mock(ExtensionRepository.class)), vehicleRepository, parkingSessionRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        given(vehicle.getId()).willReturn(VEHICLE_ID);
    }

    @Test
    void handlesInitialOrders() {
        assertThat(handler.type()).isEqualTo(OrderType.INITIAL);
    }

    // --- payment.succeeded ---

    @Test
    void successActivatesSessionAndCompletesOrder() {
        ParkingOrder order = order(PENDING_PAYMENT);
        PspEvent event = event(PspEventType.PAYMENT_SUCCEEDED, "100.00");
        givenVehicleWithoutActiveSession();

        handler.onSucceeded(order, event);

        assertThat(order.getStatus()).isEqualTo(COMPLETED);
        InOrder inOrder = inOrder(sessionActivatorService, statusHistoryService);
        inOrder.verify(sessionActivatorService).activate(order, event);
        inOrder.verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, PENDING_PAYMENT, PAID, StatusReasons.PAYMENT_CONFIRMED);
        inOrder.verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, PAID, COMPLETED, StatusReasons.SESSION_ACTIVATED);
    }

    @Test
    void vehicleIsLockedBeforeLookingForAnActiveSession() {
        givenVehicleWithoutActiveSession();

        handler.onSucceeded(order(PENDING_PAYMENT), event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        InOrder inOrder = inOrder(vehicleRepository, parkingSessionRepository);
        inOrder.verify(vehicleRepository).findByIdForUpdate(VEHICLE_ID);
        inOrder.verify(parkingSessionRepository).existsActiveForVehicle(VEHICLE_ID, NOW);
    }

    @Test
    void amountMismatchRequiresRefund() {
        ParkingOrder order = order(PENDING_PAYMENT);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "90.00"));

        assertRefundRequired(order, PENDING_PAYMENT, StatusReasons.AMOUNT_MISMATCH);
        verifyNoInteractions(vehicleRepository, parkingSessionRepository);
    }

    @Test
    void secondPaidOrderForSameVehicleRequiresRefund() {
        ParkingOrder order = order(PENDING_PAYMENT);
        given(vehicleRepository.findByIdForUpdate(VEHICLE_ID)).willReturn(Optional.of(vehicle));
        given(parkingSessionRepository.existsActiveForVehicle(VEHICLE_ID, NOW)).willReturn(true);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertRefundRequired(order, PENDING_PAYMENT, StatusReasons.VEHICLE_ALREADY_ACTIVE);
    }

    @Test
    void lateSuccessAfterExpiryRequiresRefund() {
        ParkingOrder order = order(EXPIRED);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertRefundRequired(order, EXPIRED, StatusReasons.LATE_PAYMENT);
    }

    @Test
    void successAfterFailureRequiresRefund() {
        ParkingOrder order = order(FAILED);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertRefundRequired(order, FAILED, StatusReasons.LATE_PAYMENT);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"COMPLETED", "REFUND_REQUIRED", "PAID", "REFUNDED"})
    void repeatedSuccessDoesNothing(OrderStatus status) {
        ParkingOrder order = order(status);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertThat(order.getStatus()).isEqualTo(status);
        verifyNoInteractions(sessionActivatorService, statusHistoryService, vehicleRepository, parkingSessionRepository);
    }

    @Test
    void lateSuccessOfOrderWithoutPaymentIdStoresTheChargedPayment() {
        ParkingOrder order = order(EXPIRED);
        order.setPspPaymentId(null);

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertRefundRequired(order, EXPIRED, StatusReasons.LATE_PAYMENT);
    }

    @Test
    void paymentIdMismatchRefundsTheChargedPayment() {
        ParkingOrder order = order(PENDING_PAYMENT);
        order.setPspPaymentId("p-other");

        handler.onSucceeded(order, event(PspEventType.PAYMENT_SUCCEEDED, "100.00"));

        assertRefundRequired(order, PENDING_PAYMENT, StatusReasons.PAYMENT_ID_MISMATCH);
    }

    // --- payment.expired ---

    @Test
    void expiredEventExpiresPendingOrder() {
        ParkingOrder order = order(PENDING_PAYMENT);

        handler.onExpired(order, event(PspEventType.PAYMENT_EXPIRED, "100.00"));

        assertThat(order.getStatus()).isEqualTo(EXPIRED);
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, PENDING_PAYMENT, EXPIRED, StatusReasons.PSP_PAYMENT_EXPIRED);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
    void expiredEventChangesNothingElse(OrderStatus status) {
        ParkingOrder order = order(status);

        handler.onExpired(order, event(PspEventType.PAYMENT_EXPIRED, "100.00"));

        assertThat(order.getStatus()).isEqualTo(status);
        verifyNoInteractions(statusHistoryService);
    }

    // --- payment.failed ---

    @Test
    void failedEventFailsPendingOrder() {
        ParkingOrder order = order(PENDING_PAYMENT);

        handler.onFailed(order, event(PspEventType.PAYMENT_FAILED, "100.00"));

        assertThat(order.getStatus()).isEqualTo(FAILED);
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, PENDING_PAYMENT, FAILED, StatusReasons.PSP_PAYMENT_FAILED);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
    void failedEventChangesNothingElse(OrderStatus status) {
        ParkingOrder order = order(status);

        handler.onFailed(order, event(PspEventType.PAYMENT_FAILED, "100.00"));

        assertThat(order.getStatus()).isEqualTo(status);
        verifyNoInteractions(statusHistoryService);
    }

    // --- helpers ---

    private void givenVehicleWithoutActiveSession() {
        given(vehicleRepository.findByIdForUpdate(VEHICLE_ID)).willReturn(Optional.of(vehicle));
        given(parkingSessionRepository.existsActiveForVehicle(VEHICLE_ID, NOW)).willReturn(false);
    }

    private void assertRefundRequired(ParkingOrder order, OrderStatus from, StatusReasons reason) {
        assertThat(order.getStatus()).isEqualTo(REFUND_REQUIRED);
        // RefundJob trazi povracaj po ovim ID-jevima, pa moraju biti sacuvani.
        assertThat(order.getPspPaymentId()).isEqualTo("p-1");
        assertThat(order.getGlobalTransactionId()).isEqualTo("GTX-1");
        assertThat(order.getRefundNextAttemptAt()).isNull();
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, from, REFUND_REQUIRED, reason);
        verify(sessionActivatorService, never()).activate(any(), any());
    }

    private ParkingOrder order(OrderStatus status) {
        return ParkingOrder.builder()
                .vehicle(vehicle)
                .type(OrderType.INITIAL)
                .status(status)
                .durationMin(60)
                .amount(new BigDecimal("100.00"))
                .currency("RSD")
                .merchantOrderId("o-1")
                .pspPaymentId("p-1")
                .build();
    }

    private static PspEvent event(PspEventType type, String amount) {
        return new PspEvent("evt-1", type, "p-1", "o-1", new BigDecimal(amount), "RSD",
                type == PspEventType.PAYMENT_SUCCEEDED ? "GTX-1" : null, NOW);
    }
}
