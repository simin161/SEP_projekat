package rs.sep.parking.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Ends sessions whose paid time is over. A session whose extension still waits for payment is not ended at once
 * but kept in EXPIRED_PENDING_EXTENSION for a grace period, because the driver started to pay in time and only
 * the confirmation is late (spec, special case 7).
 */
@Slf4j
@Service
public class SessionExpiryJob {

    static final int BATCH_SIZE = 200;

    private final ParkingSessionRepository sessions;
    private final ExtensionRepository extensions;
    private final StatusHistoryService statusHistoryService;
    private final ParkingProperties parkingProperties;
    private final TransactionTemplate tx;
    private final Clock clock;

    public SessionExpiryJob(ParkingSessionRepository sessions, ExtensionRepository extensions,
                            StatusHistoryService statusHistoryService, ParkingProperties parkingProperties,
                            PlatformTransactionManager transactionManager, Clock clock) {
        this.sessions = sessions;
        this.extensions = extensions;
        this.statusHistoryService = statusHistoryService;
        this.parkingProperties = parkingProperties;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${sep.session-expiry.interval:10s}",
            initialDelayString = "${sep.session-expiry.initial-delay:10s}")
    public void run() {
        Instant now = clock.instant();
        for (UUID id : sessions.findDueForExpiry(now, now.minus(parkingProperties.extensionGrace()), BATCH_SIZE)) {
            try {
                tx.executeWithoutResult(status -> settle(id));
            } catch (RuntimeException e) {
                // One bad session does not stop the others; it is tried again in the next round.
                log.error("Expiry of session {} failed", id, e);
            }
        }
    }

    private void settle(UUID sessionId) {
        // Locked and read again: a payment may have extended the session since it was found.
        ParkingSession session = sessions.findByIdForUpdate(sessionId).orElseThrow();
        Instant now = clock.instant();
        if (session.getStatus() == SessionStatus.EXPIRED || session.getEndAt().isAfter(now)) {
            return;
        }

        Optional<Extension> pending = extensions.findBySessionIdAndStatus(sessionId, ExtensionStatus.PENDING);
        if (pending.isEmpty()) {
            change(session, SessionStatus.EXPIRED, session.getStatus() == SessionStatus.ACTIVE
                    ? StatusReasons.PARKING_TIME_ELAPSED : StatusReasons.EXTENSION_NOT_PAID);
            return;
        }
        if (now.isBefore(session.getEndAt().plus(parkingProperties.extensionGrace()))) {
            if (session.getStatus() == SessionStatus.ACTIVE) {
                change(session, SessionStatus.EXPIRED_PENDING_EXTENSION, StatusReasons.PARKING_TIME_ELAPSED);
            }
            return;
        }

        // The order stays open: only the PSP knows whether it was paid. If it was, the driver gets a refund.
        Extension extension = pending.get();
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.EXTENSION, extension.getId(),
                extension.getStatus(), ExtensionStatus.REJECTED, StatusReasons.GRACE_ELAPSED);
        extension.setStatus(ExtensionStatus.REJECTED);
        change(session, SessionStatus.EXPIRED, StatusReasons.GRACE_ELAPSED);
    }

    private void change(ParkingSession session, SessionStatus to, StatusReasons reason) {
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.SESSION, session.getId(),
                session.getStatus(), to, reason);
        session.setStatus(to);
        log.info("Session {} is {} ({})", session.getId(), to, reason);
    }
}
