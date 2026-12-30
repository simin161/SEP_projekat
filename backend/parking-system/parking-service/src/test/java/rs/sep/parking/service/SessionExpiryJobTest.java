package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SessionExpiryJobTest {

    private static final Instant END = Instant.parse("2026-12-30T10:20:00Z");
    private static final Duration GRACE = Duration.ofMinutes(4);

    private final ParkingSessionRepository sessions = mock(ParkingSessionRepository.class);
    private final ExtensionRepository extensions = mock(ExtensionRepository.class);
    private final StatusHistoryService history = mock(StatusHistoryService.class);

    private final UUID id = UUID.randomUUID();
    private ParkingSession session;

    @BeforeEach
    void setUp() {
        session = ParkingSession.builder().status(SessionStatus.ACTIVE).endAt(END).build();
        given(sessions.findDueForExpiry(any(), any(), anyInt())).willReturn(List.of(id));
        given(sessions.findByIdForUpdate(id)).willReturn(Optional.of(session));
    }

    @Test
    void sessionWithoutAnExtensionExpiresAtItsEnd() {
        runAt(END);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        verifyTrail(SessionStatus.ACTIVE, SessionStatus.EXPIRED, StatusReasons.PARKING_TIME_ELAPSED);
    }

    @Test
    void sessionWithAPendingExtensionWaitsForThePayment() {
        Extension extension = givenPendingExtension();

        runAt(END.plusSeconds(1));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED_PENDING_EXTENSION);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.PENDING);
        verifyTrail(SessionStatus.ACTIVE, SessionStatus.EXPIRED_PENDING_EXTENSION, StatusReasons.PARKING_TIME_ELAPSED);
    }

    @Test
    void waitingSessionIsLeftAloneDuringTheGrace() {
        givenPendingExtension();
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);

        runAt(END.plus(GRACE).minusSeconds(1));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED_PENDING_EXTENSION);
        verifyNoInteractions(history);
    }

    @Test
    void sessionExpiresWhenTheGraceEndsWithoutAPayment() {
        Extension extension = givenPendingExtension();
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);

        runAt(END.plus(GRACE));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session.getEndAt()).isEqualTo(END);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.REJECTED);
        verifyTrail(SessionStatus.EXPIRED_PENDING_EXTENSION, SessionStatus.EXPIRED, StatusReasons.GRACE_ELAPSED);
        verify(history).recordPaymentStatusChange(StatusEntityType.EXTENSION, null, ExtensionStatus.PENDING,
                ExtensionStatus.REJECTED, StatusReasons.GRACE_ELAPSED);
    }

    @Test
    void waitingSessionExpiresAsSoonAsItsExtensionFails() {
        session.setStatus(SessionStatus.EXPIRED_PENDING_EXTENSION);

        runAt(END.plusSeconds(30));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        verifyTrail(SessionStatus.EXPIRED_PENDING_EXTENSION, SessionStatus.EXPIRED, StatusReasons.EXTENSION_NOT_PAID);
    }

    @Test
    void sessionExtendedSinceItWasFoundIsLeftAlone() {
        session.setEndAt(END.plus(Duration.ofHours(1)));

        runAt(END.plusSeconds(1));

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        verifyNoInteractions(history);
    }

    @Test
    void oneBadSessionDoesNotStopTheOthers() {
        UUID bad = UUID.randomUUID();
        given(sessions.findDueForExpiry(any(), any(), anyInt())).willReturn(List.of(bad, id));
        given(sessions.findByIdForUpdate(bad)).willThrow(new IllegalStateException("broken"));

        runAt(END);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
    }

    private void runAt(Instant now) {
        new SessionExpiryJob(sessions, extensions, history,
                new ParkingProperties(ZoneOffset.UTC, Duration.ofMinutes(15), GRACE),
                mock(PlatformTransactionManager.class), Clock.fixed(now, ZoneOffset.UTC)).run();
        verify(sessions).findDueForExpiry(now, now.minus(GRACE), SessionExpiryJob.BATCH_SIZE);
    }

    private Extension givenPendingExtension() {
        Extension extension = Extension.builder().session(session).build();
        given(extensions.findBySessionIdAndStatus(id, ExtensionStatus.PENDING)).willReturn(Optional.of(extension));
        return extension;
    }

    private void verifyTrail(SessionStatus from, SessionStatus to, StatusReasons reason) {
        verify(history).recordPaymentStatusChange(StatusEntityType.SESSION, null, from, to, reason);
    }
}
