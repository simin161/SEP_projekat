package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.HttpClientErrorException;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.components.PaymentMatcher;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PaymentStatusResponse;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.handlers.InitialOrderPaymentHandler;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.repositories.WebhookInboxRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The job with the real webhook processing behind it (WebhookService, handler, matcher), so a lost webhook is
 * shown to end the same way as a delivered one. Only the database, the PSP and the clock are replaced.
 */
class ReconciliationJobTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-12-16T10:15:00Z");
    private static final Instant NOW = Instant.parse("2026-12-16T10:05:00Z");

    private final ParkingOrderRepository orders = mock(ParkingOrderRepository.class);
    private final PspClient psp = mock(PspClient.class);
    private final StatusHistoryService history = mock(StatusHistoryService.class);
    private final ExtensionRepository extensions = mock(ExtensionRepository.class);
    private final OrderStatusService orderStatus = new OrderStatusService(history, extensions);
    private final SessionActivatorService activator = mock(SessionActivatorService.class);
    private final WebhookInboxRepository inbox = mock(WebhookInboxRepository.class);
    private final VehicleRepository vehicles = mock(VehicleRepository.class);
    private final Vehicle vehicle = mock(Vehicle.class);

    private final UUID orderId = UUID.randomUUID();
    private ParkingOrder order;

    @BeforeEach
    void setUp() {
        UUID vehicleId = UUID.randomUUID();
        given(vehicle.getId()).willReturn(vehicleId);
        given(vehicles.findByIdForUpdate(vehicleId)).willReturn(Optional.of(vehicle));
        given(inbox.insertIfAbsent(anyString(), anyString(), anyString(), any())).willReturn(1);
        order = givenOrder(orderId, "o-1");
        givenDue(List.of(orderId));
    }

    // --- what the PSP says decides the order ---

    @Test
    void paidOrderWithLostWebhookGetsItsSession() {
        pspAnswers("SUCCEEDED");

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        verify(activator).activate(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"EXPIRED, EXPIRED", "FAILED, FAILED"})
    void unpaidOrderEndsLikeThePayment(String pspStatus, OrderStatus expected) {
        pspAnswers(pspStatus);

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(expected);
        verifyNoInteractions(activator);
    }

    @ParameterizedTest
    @CsvSource({"PENDING", "SOMETHING_NEW"})
    void unfinishedOrUnknownStatusLeavesTheOrderWaiting(String pspStatus) {
        pspAnswers(pspStatus);

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(history, activator);
    }

    @Test
    void wrongAmountIsRefundedLikeInTheWebhook() {
        given(psp.findPayment("o-1")).willReturn(Optional.of(new PaymentStatusResponse("p-1", "o-1", "SUCCEEDED",
                new BigDecimal("1.00"), "RSD", "GTX-1", EXPIRES_AT)));

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_REQUIRED);
        verifyNoInteractions(activator);
    }

    // --- payment found too late ---

    @Test
    void paymentFoundWithinTheGraceStillActivates() {
        pspAnswers("SUCCEEDED");

        jobAt(EXPIRES_AT.plus(ReconciliationJob.GRACE)).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void paymentFoundAfterTheGraceIsRefundedNotActivated() {
        pspAnswers("SUCCEEDED");

        jobAt(EXPIRES_AT.plus(ReconciliationJob.GRACE).plusSeconds(1)).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_REQUIRED);
        assertThat(order.getPspPaymentId()).isEqualTo("p-1");
        assertThat(order.getGlobalTransactionId()).isEqualTo("GTX-1");
        verify(history).recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), OrderStatus.PENDING_PAYMENT,
                OrderStatus.EXPIRED, StatusReasons.PAYMENT_WINDOW_ELAPSED);
        verify(history).recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), OrderStatus.EXPIRED,
                OrderStatus.REFUND_REQUIRED, StatusReasons.LATE_PAYMENT);
        verifyNoInteractions(activator);
    }

    @Test
    void webhookThatArrivesDuringTheCheckWins() {
        // The PSP was asked while the order was waiting, but the webhook completed it before the answer was applied.
        ParkingOrder completed = order("o-1");
        completed.setStatus(OrderStatus.COMPLETED);
        given(orders.findLockedByMerchantOrderId("o-1")).willReturn(Optional.of(completed));
        pspAnswers("SUCCEEDED");

        jobAt(EXPIRES_AT.plus(Duration.ofHours(1))).run();

        assertThat(completed.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        verifyNoInteractions(history, activator);
    }

    // --- the PSP has no payment ---

    @Test
    void orderNeverSentToPspExpiresAfterItsWindow() {
        order.setPspPaymentId(null);
        given(psp.findPayment("o-1")).willReturn(Optional.empty());

        jobAt(EXPIRES_AT.plus(ReconciliationJob.GRACE).plusSeconds(1)).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        verify(history).recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), OrderStatus.PENDING_PAYMENT,
                OrderStatus.EXPIRED, StatusReasons.PAYMENT_WINDOW_ELAPSED);
    }

    @Test
    void expiredExtensionOrderAlsoClosesItsExtension() {
        order.setType(OrderType.EXTENSION);
        order.setPspPaymentId(null);
        Extension extension = Extension.builder().order(order).build();
        given(extensions.findByOrderId(order.getId())).willReturn(Optional.of(extension));
        given(psp.findPayment("o-1")).willReturn(Optional.empty());

        jobAt(EXPIRES_AT.plus(ReconciliationJob.GRACE).plusSeconds(1)).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.REJECTED);
    }

    @Test
    void orderNeverSentToPspCanStillBePaidInsideItsWindow() {
        order.setPspPaymentId(null);
        given(psp.findPayment("o-1")).willReturn(Optional.empty());

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void startedPaymentUnknownToPspIsNotExpired() {
        // We hold a payment id, so "not found" means something is wrong, not that nobody paid.
        given(psp.findPayment("o-1")).willReturn(Optional.empty());

        jobAt(EXPIRES_AT.plus(Duration.ofHours(1))).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    // --- the round itself ---

    @Test
    void takenOrdersArePostponedSoTheyAreCheckedAgainLater() {
        pspAnswers("PENDING");

        jobAt(NOW).run();

        verify(orders, atLeastOnce()).lockDuePspChecks(NOW.minus(ReconciliationJob.MIN_AGE), NOW, ReconciliationJob.BATCH_SIZE);
        verify(orders).postponePspChecks(List.of(orderId), NOW.plus(ReconciliationJob.RECHECK_AFTER));
    }

    @Test
    void unavailablePspEndsTheRoundAndChangesNothing() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i <= ReconciliationJob.MAX_FAILURES_IN_A_ROW; i++) {
            UUID id = UUID.randomUUID();
            givenOrder(id, "down-" + i);
            ids.add(id);
        }
        givenDue(ids);
        given(psp.findPayment(anyString())).willThrow(new PspUnavailableException("down"));

        jobAt(NOW).run();

        verify(psp, times(ReconciliationJob.MAX_FAILURES_IN_A_ROW)).findPayment(anyString());
        verifyNoInteractions(history, activator);
    }

    @Test
    void orderThePspAlwaysFailsOnDoesNotBlockTheOnesBehindIt() {
        UUID secondId = UUID.randomUUID();
        ParkingOrder second = givenOrder(secondId, "o-2");
        givenDue(List.of(orderId, secondId));
        given(psp.findPayment("o-1")).willThrow(new PspUnavailableException("PSP answered 500"));
        given(psp.findPayment("o-2")).willReturn(Optional.of(payment("o-2", "SUCCEEDED")));

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(second.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void oneBadOrderDoesNotStopTheOthers() {
        UUID secondId = UUID.randomUUID();
        ParkingOrder second = givenOrder(secondId, "o-2");
        givenDue(List.of(orderId, secondId));
        given(psp.findPayment("o-1")).willThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST));
        given(psp.findPayment("o-2")).willReturn(Optional.of(payment("o-2", "SUCCEEDED")));

        jobAt(NOW).run();

        assertThat(second.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void roundGoesOnUntilNothingIsDue() {
        // After an outage many orders wait; one batch per round would reach the last ones too late.
        UUID secondId = UUID.randomUUID();
        ParkingOrder second = givenOrder(secondId, "o-2");
        given(orders.lockDuePspChecks(any(), any(), anyInt()))
                .willReturn(List.of(orderId), List.of(secondId), List.of());
        pspAnswers("SUCCEEDED");
        given(psp.findPayment("o-2")).willReturn(Optional.of(payment("o-2", "SUCCEEDED")));

        jobAt(NOW).run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(second.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void orderSettledInTheMeantimeIsNotAskedAbout() {
        order.setStatus(OrderStatus.COMPLETED);

        jobAt(NOW).run();

        verifyNoInteractions(psp);
    }

    // --- helpers ---

    private ReconciliationJob jobAt(Instant now) {
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        InitialOrderPaymentHandler handler = new InitialOrderPaymentHandler(new PaymentMatcher(), activator, orderStatus,
                vehicles, mock(ParkingSessionRepository.class), clock);
        WebhookService webhookService = new WebhookService(inbox, orders, List.of(handler), clock);
        return new ReconciliationJob(orders, psp, webhookService, orderStatus, mock(PlatformTransactionManager.class),
                clock);
    }

    private void givenDue(List<UUID> ids) {
        given(orders.lockDuePspChecks(any(), any(), anyInt())).willReturn(ids, List.of());
    }

    private void pspAnswers(String status) {
        given(psp.findPayment("o-1")).willReturn(Optional.of(payment("o-1", status)));
    }

    private static PaymentStatusResponse payment(String merchantOrderId, String status) {
        return new PaymentStatusResponse("p-1", merchantOrderId, status, new BigDecimal("100.00"), "RSD",
                "SUCCEEDED".equals(status) ? "GTX-1" : null, EXPIRES_AT);
    }

    private ParkingOrder givenOrder(UUID id, String merchantOrderId) {
        ParkingOrder created = order(merchantOrderId);
        given(orders.findById(id)).willReturn(Optional.of(created));
        given(orders.findLockedByMerchantOrderId(merchantOrderId)).willReturn(Optional.of(created));
        return created;
    }

    private ParkingOrder order(String merchantOrderId) {
        return ParkingOrder.builder().type(OrderType.INITIAL).status(OrderStatus.PENDING_PAYMENT).vehicle(vehicle)
                .durationMin(60).amount(new BigDecimal("100.00")).currency("RSD").merchantOrderId(merchantOrderId)
                .pspPaymentId("p-1").expiresAt(EXPIRES_AT).build();
    }
}
