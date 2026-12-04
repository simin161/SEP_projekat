package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.AppUser;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.ScheduledNotification;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.enums.NotificationStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.AppUserRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.ScheduledNotificationRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
class SessionActivatorServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:30:00Z");
    private static final UUID ANA = UUID.randomUUID();

    @Mock
    ParkingSessionRepository parkingSessionRepository;

    @Mock
    ScheduledNotificationRepository scheduledNotificationRepository;

    @Mock
    AppUserRepository appUserRepository;

    @Mock
    StatusHistoryService statusHistoryService;

    SessionActivatorService activator;

    private final Vehicle vehicle = mock(Vehicle.class, withSettings().strictness(Strictness.LENIENT));
    private final Zone zone = mock(Zone.class, withSettings().strictness(Strictness.LENIENT));

    @BeforeEach
    void setUp() {
        activator = new SessionActivatorService(parkingSessionRepository, scheduledNotificationRepository, appUserRepository,
                statusHistoryService, Clock.fixed(NOW, ZoneOffset.UTC));
        given(parkingSessionRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(appUserRepository.findById(ANA))
                .willReturn(Optional.of(AppUser.builder().notifyBeforeMin(5).build()));
    }

    @Test
    void sessionStartsAtConfirmationAndLastsTheOrderedDuration() {
        ParkingSession session = activator.activate(order(60, "p-1"), succeeded("p-1"));

        assertThat(session.getUserId()).isEqualTo(ANA);
        assertThat(session.getVehicle()).isSameAs(vehicle);
        assertThat(session.getZone()).isSameAs(zone);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getStartAt()).isEqualTo("2026-11-24T19:30:00Z");
        assertThat(session.getEndAt()).isEqualTo("2026-11-24T20:30:00Z");
        assertThat(session.getExtensionsCount()).isZero();
        verify(parkingSessionRepository).save(session);
    }

    @Test
    void sessionTrailStartsWithPaymentConfirmed() {
        ParkingSession session = activator.activate(order(60, "p-1"), succeeded("p-1"));

        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.SESSION, session.getId(), null, SessionStatus.ACTIVE,
                StatusReasons.PAYMENT_CONFIRMED);
    }

    @Test
    void orderKeepsSessionAndTransactionIds() {
        ParkingOrder order = order(60, "p-1");

        ParkingSession session = activator.activate(order, succeeded("p-1"));

        assertThat(order.getSession()).isSameAs(session);
        assertThat(order.getGlobalTransactionId()).isEqualTo("GTX-1");
        assertThat(order.getPspPaymentId()).isEqualTo("p-1");
    }

    @Test
    void lostPaymentIdIsFilledFromTheEvent() {
        ParkingOrder order = order(60, null);

        activator.activate(order, succeeded("p-9"));

        assertThat(order.getPspPaymentId()).isEqualTo("p-9");
    }

    @Test
    void reminderIsScheduledBeforeTheEnd() {
        ParkingSession session = activator.activate(order(60, "p-1"), succeeded("p-1"));

        ScheduledNotification notification = savedNotification();
        assertThat(notification.getSession()).isSameAs(session);
        assertThat(notification.getSendAt()).isEqualTo("2026-11-24T20:25:00Z");
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(notification.getAttempts()).isZero();
        assertThat(notification.getSentAt()).isNull();
    }

    @Test
    void shortSessionSchedulesNotificationNow() {
        activator.activate(order(3, "p-1"), succeeded("p-1"));

        assertThat(savedNotification().getSendAt()).isEqualTo(NOW);
    }

    // --- helpers ---

    private ScheduledNotification savedNotification() {
        ArgumentCaptor<ScheduledNotification> saved = ArgumentCaptor.forClass(ScheduledNotification.class);
        verify(scheduledNotificationRepository).save(saved.capture());
        return saved.getValue();
    }

    private ParkingOrder order(int minutes, String pspPaymentId) {
        return ParkingOrder.builder()
                .userId(ANA)
                .vehicle(vehicle)
                .zone(zone)
                .type(OrderType.INITIAL)
                .durationMin(minutes)
                .amount(new BigDecimal("100.00"))
                .currency("RSD")
                .merchantOrderId("o-1")
                .pspPaymentId(pspPaymentId)
                .build();
    }

    private static PspEvent succeeded(String paymentId) {
        return new PspEvent("evt-1", PspEventType.PAYMENT_SUCCEEDED, paymentId, "o-1", new BigDecimal("100.00"),
                "RSD", "GTX-1", NOW);
    }
}
