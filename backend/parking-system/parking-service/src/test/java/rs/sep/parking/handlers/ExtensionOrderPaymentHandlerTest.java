package rs.sep.parking.handlers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import rs.sep.parking.common.components.PaymentMatcher;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.service.OrderStatusService;
import rs.sep.parking.service.StatusHistoryService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class ExtensionOrderPaymentHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:05:00Z");
    private static final Instant OLD_END = Instant.parse("2026-12-30T10:20:00Z");
    private static final Instant NEW_END = Instant.parse("2026-12-30T11:20:00Z");
    private static final Duration GRACE = Duration.ofMinutes(4);

    private final StatusHistoryService history = mock(StatusHistoryService.class);
    private final ExtensionRepository extensions = mock(ExtensionRepository.class);
    private final ParkingSessionRepository sessions = mock(ParkingSessionRepository.class);
    private final VehicleRepository vehicles = mock(VehicleRepository.class);

    private ExtensionOrderPaymentHandler handler;
    private ParkingSession session;
    private ParkingOrder order;
    private Extension extension;

    @BeforeEach
    void setUp() {
        handler = handlerAt(NOW);
        Vehicle vehicle = Vehicle.builder().build();
        given(vehicles.findByIdForUpdate(any())).willReturn(Optional.of(vehicle));
        session = ParkingSession.builder().vehicle(vehicle).status(SessionStatus.ACTIVE).endAt(OLD_END).extensionsCount(1).build();
        order = ParkingOrder.builder().type(OrderType.EXTENSION).status(OrderStatus.PENDING_PAYMENT).session(session)
                .durationMin(60).amount(new BigDecimal("50.00")).currency("RSD").pspPaymentId("p-1").build();
        extension = Extension.builder().session(session).order(order).durationMin(60).previousEndAt(OLD_END).build();
        given(sessions.findByIdForUpdate(any())).willReturn(Optional.of(session));
        given(extensions.findByOrderId(any())).willReturn(Optional.of(extension));
    }

    @Test
    void handlesExtensionOrders() {
        assertThat(handler.type()).isEqualTo(OrderType.EXTENSION);
    }

    // --- payment.succeeded ---

    @Test
    void successMovesTheEndFromTheOldEnd() {
        handler.onSucceeded(order, succeeded("50.00"));

        assertThat(session.getEndAt()).isEqualTo(NEW_END);
        assertThat(session.getExtensionsCount()).isEqualTo(2);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.APPLIED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.getGlobalTransactionId()).isEqualTo("GTX-1");
        verifyTrail(OrderStatus.PENDING_PAYMENT, OrderStatus.PAID, StatusReasons.PAYMENT_CONFIRMED);
        verifyTrail(OrderStatus.PAID, OrderStatus.COMPLETED, StatusReasons.SESSION_EXTENDED);
        verifyExtensionTrail(ExtensionStatus.APPLIED, StatusReasons.PAYMENT_CONFIRMED);
    }

    @Test
    void successStoresThePaymentIdWhenItWasLost() {
        order.setPspPaymentId(null);

        handler.onSucceeded(order, succeeded("50.00"));

        assertThat(order.getPspPaymentId()).isEqualTo("p-1");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void repeatedSuccessExtendsOnlyOnce() {
        handler.onSucceeded(order, succeeded("50.00"));
        handler.onSucceeded(order, succeeded("50.00"));

        assertThat(session.getEndAt()).isEqualTo(NEW_END);
        assertThat(session.getExtensionsCount()).isEqualTo(2);
    }

    @Test
    void wrongAmountIsRefundedAndDoesNotExtend() {
        handler.onSucceeded(order, succeeded("5.00"));

        assertRefunded(OrderStatus.PENDING_PAYMENT, StatusReasons.AMOUNT_MISMATCH);
        verifyExtensionTrail(ExtensionStatus.REJECTED, StatusReasons.AMOUNT_MISMATCH);
    }

    // --- payment confirmed after the end of the session ---

    @ParameterizedTest
    @EnumSource(value = SessionStatus.class, names = {"ACTIVE", "EXPIRED_PENDING_EXTENSION"})
    void successInsideTheGraceRevivesTheSessionFromTheOldEnd(SessionStatus status) {
        session.setStatus(status);

        handlerAt(OLD_END.plus(GRACE).minusSeconds(1)).onSucceeded(order, succeeded("50.00"));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getEndAt()).isEqualTo(NEW_END);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.APPLIED);
    }

    @Test
    void revivedSessionLeavesATrail() {
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);

        handlerAt(OLD_END.plusSeconds(1)).onSucceeded(order, succeeded("50.00"));

        verify(history).recordPaymentStatusChange(StatusEntityType.SESSION, null,
                SessionStatus.EXPIRED_PENDING_EXTENSION, SessionStatus.ACTIVE, StatusReasons.SESSION_EXTENDED);
    }

    @Test
    void successAfterTheGraceIsRefundedEvenBeforeTheJobEndsTheSession() {
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);

        handlerAt(OLD_END.plus(GRACE)).onSucceeded(order, succeeded("50.00"));

        assertRefunded(OrderStatus.PENDING_PAYMENT, StatusReasons.SESSION_ENDED);
        verifyExtensionTrail(ExtensionStatus.REJECTED, StatusReasons.SESSION_ENDED);
    }

    @Test
    void successForAnExpiredSessionIsRefunded() {
        session.setStatus(SessionStatus.EXPIRED);
        extension.setStatus(ExtensionStatus.REJECTED);

        handlerAt(OLD_END.plus(GRACE).plusSeconds(30)).onSucceeded(order, succeeded("50.00"));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertRefunded(OrderStatus.PENDING_PAYMENT, StatusReasons.SESSION_ENDED);
    }

    @Test
    void endedSessionIsNotRevivedNextToANewOneOfTheSameVehicle() {
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);
        Instant late = OLD_END.plusSeconds(60);
        given(sessions.existsActiveForVehicle(null, late)).willReturn(true);

        handlerAt(late).onSucceeded(order, succeeded("50.00"));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED_PENDING_EXTENSION);
        assertRefunded(OrderStatus.PENDING_PAYMENT, StatusReasons.VEHICLE_ALREADY_ACTIVE);
        verify(vehicles).findByIdForUpdate(null);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"EXPIRED", "FAILED"})
    void successAfterTheOrderWasClosedIsRefunded(OrderStatus closed) {
        order.setStatus(closed);
        extension.setStatus(ExtensionStatus.REJECTED);

        handler.onSucceeded(order, succeeded("50.00"));

        assertRefunded(closed, StatusReasons.LATE_PAYMENT);
    }

    // --- payment.failed and payment.expired ---

    @Test
    void failureKeepsThePaidTimeAndFreesTheSessionForANewExtension() {
        handler.onFailed(order, event(PspEventType.PAYMENT_FAILED, "50.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        assertUnchangedSession();
        verifyExtensionTrail(ExtensionStatus.REJECTED, StatusReasons.PSP_PAYMENT_FAILED);
    }

    @Test
    void expiryKeepsThePaidTimeAndFreesTheSessionForANewExtension() {
        handler.onExpired(order, event(PspEventType.PAYMENT_EXPIRED, "50.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        assertUnchangedSession();
        verifyExtensionTrail(ExtensionStatus.REJECTED, StatusReasons.PSP_PAYMENT_EXPIRED);
    }

    @Test
    void failureAfterSuccessTakesNothingBack() {
        order.setStatus(OrderStatus.COMPLETED);
        extension.setStatus(ExtensionStatus.APPLIED);

        handler.onFailed(order, event(PspEventType.PAYMENT_FAILED, "50.00"));
        handler.onExpired(order, event(PspEventType.PAYMENT_EXPIRED, "50.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.APPLIED);
        verifyNoInteractions(history);
    }

    private ExtensionOrderPaymentHandler handlerAt(Instant now) {
        return new ExtensionOrderPaymentHandler(new PaymentMatcher(), new OrderStatusService(history, extensions),
                history, extensions, sessions, vehicles,
                new ParkingProperties(ZoneOffset.UTC, Duration.ofMinutes(15), GRACE), Clock.fixed(now, ZoneOffset.UTC));
    }

    private void assertRefunded(OrderStatus from, StatusReasons reason) {
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_REQUIRED);
        assertThat(order.getPspPaymentId()).isEqualTo("p-1");
        assertThat(order.getGlobalTransactionId()).isEqualTo("GTX-1");
        assertUnchangedSession();
        verifyTrail(from, OrderStatus.REFUND_REQUIRED, reason);
    }

    private void assertUnchangedSession() {
        assertThat(session.getEndAt()).isEqualTo(OLD_END);
        assertThat(session.getExtensionsCount()).isEqualTo(1);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.REJECTED);
    }

    private void verifyTrail(OrderStatus from, OrderStatus to, StatusReasons reason) {
        verify(history).recordPaymentStatusChange(StatusEntityType.ORDER, null, from, to, reason);
    }

    private void verifyExtensionTrail(ExtensionStatus to, StatusReasons reason) {
        verify(history).recordPaymentStatusChange(StatusEntityType.EXTENSION, null, ExtensionStatus.PENDING, to, reason);
    }

    private static PspEvent succeeded(String amount) {
        return event(PspEventType.PAYMENT_SUCCEEDED, amount);
    }

    private static PspEvent event(PspEventType type, String amount) {
        return new PspEvent("evt-1", type, "p-1", "o-1", new BigDecimal(amount), "RSD",
                type == PspEventType.PAYMENT_SUCCEEDED ? "GTX-1" : null, NOW);
    }
}
