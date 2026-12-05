package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.AppUser;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.ScheduledNotification;
import rs.sep.parking.model.enums.NotificationStatus;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.AppUserRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.ScheduledNotificationRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SessionActivatorService {

    private final ParkingSessionRepository parkingSessionRepository;
    private final ScheduledNotificationRepository scheduledNotificationRepository;
    private final AppUserRepository appUserRepository;
    private final StatusHistoryService statusHistoryService;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public ParkingSession activate(ParkingOrder order, PspEvent event) {
        // The session exists only once the payment is confirmed, so it starts now, not when the order was made.
        Instant startAt = clock.instant();
        Instant endAt = startAt.plus(Duration.ofMinutes(order.getDurationMin()));

        ParkingSession session = parkingSessionRepository.save(ParkingSession.builder()
                .userId(order.getUserId())
                .vehicle(order.getVehicle())
                .zone(order.getZone())
                .status(SessionStatus.ACTIVE)
                .startAt(startAt)
                .endAt(endAt)
                .extensionsCount(0)
                .build());
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.SESSION, session.getId(), null, SessionStatus.ACTIVE,
                StatusReasons.PAYMENT_CONFIRMED);

        order.setSession(session);
        order.setGlobalTransactionId(event.globalTransactionId());
        if (order.getPspPaymentId() == null) {
            // The PSP's answer to starting the payment may have been lost; the webhook still names the payment.
            order.setPspPaymentId(event.paymentId());
        }

        scheduledNotificationRepository.save(ScheduledNotification.builder()
                .session(session)
                .sendAt(reminderTime(order, startAt, endAt))
                .status(NotificationStatus.PENDING)
                .attempts(0)
                .build());
        return session;
    }

    private Instant reminderTime(ParkingOrder order, Instant startAt, Instant endAt) {
        AppUser user = appUserRepository.findById(order.getUserId())
                .orElseThrow(() -> new IllegalStateException("User " + order.getUserId() + " of order "
                        + order.getId() + " not found"));
        Instant reminder = endAt.minus(Duration.ofMinutes(user.getNotifyBeforeMin()));
        return reminder.isBefore(startAt) ? startAt : reminder;
    }
}
