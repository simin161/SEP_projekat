package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import rs.sep.parking.dto.ParkingSessionResponse;
import rs.sep.parking.dto.ParkingSessionResponse.PaymentLine;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
class ParkingSessionServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:40:00Z");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID G1 = UUID.randomUUID();

    @Mock
    ParkingSessionRepository parkingSessionRepository;

    @Mock
    ParkingOrderRepository parkingOrderRepository;

    ParkingSessionService service;

    private final Zone g1 = entity(Zone.class);
    private final Vehicle vehicle = entity(Vehicle.class);

    @BeforeEach
    void setUp() {
        service = new ParkingSessionService(parkingSessionRepository, parkingOrderRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
        given(g1.getId()).willReturn(G1);
        given(g1.getName()).willReturn("Prva zona – Stari grad");
        given(vehicle.getPlateNumber()).willReturn("NS123AB");
    }

    // --- active ---

    @Test
    void activeSessionsShowRemainingTime() {
        ParkingSession first = session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE);
        ParkingSession second = session(Instant.parse("2026-11-24T20:30:00Z"), SessionStatus.ACTIVE);
        given(parkingSessionRepository.findActive(ANA, NOW)).willReturn(List.of(first, second));

        List<ParkingSessionResponse> active = service.active(ANA);

        assertThat(active).extracting(ParkingSessionResponse::remainingSeconds).containsExactly(1200L, 3000L);
        assertThat(active).extracting(ParkingSessionResponse::displayStatus)
                .containsOnly(SessionStatus.ACTIVE);
    }

    @Test
    void activeSessionShowsZoneAndVehicle() {
        ParkingSession session = session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE);
        given(parkingSessionRepository.findActive(ANA, NOW)).willReturn(List.of(session));

        ParkingSessionResponse response = service.active(ANA).getFirst();

        assertThat(response.id()).isEqualTo(session.getId());
        assertThat(response.zoneId()).isEqualTo(G1);
        assertThat(response.zoneName()).isEqualTo("Prva zona – Stari grad");
        assertThat(response.plateNumber()).isEqualTo("NS123AB");
        assertThat(response.startAt()).isEqualTo(session.getStartAt());
        assertThat(response.endAt()).isEqualTo("2026-11-24T20:00:00Z");
        assertThat(response.extensionsCount()).isZero();
    }

    @Test
    void noActiveSessionRunsNoPaymentQuery() {
        given(parkingSessionRepository.findActive(ANA, NOW)).willReturn(List.of());

        assertThat(service.active(ANA)).isEmpty();

        verify(parkingOrderRepository, never()).findAllBySessionIdInOrderByCreatedAtAsc(anyCollection());
    }

    // --- history ---

    @Test
    void endedSessionShowsAsExpiredWithNoTimeLeft() {
        ParkingSession ended = session(Instant.parse("2026-11-24T19:30:00Z"), SessionStatus.ACTIVE);
        givenHistory(ended);

        ParkingSessionResponse response = service.history(ANA, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(response.displayStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(response.remainingSeconds()).isZero();
    }

    @Test
    void sessionEndingExactlyNowIsExpired() {
        givenHistory(session(NOW, SessionStatus.ACTIVE));

        ParkingSessionResponse response = service.history(ANA, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(response.displayStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(response.remainingSeconds()).isZero();
    }

    @Test
    void storedNonActiveStatusIsShownAsIs() {
        givenHistory(session(Instant.parse("2026-11-24T19:30:00Z"), SessionStatus.EXPIRED_PENDING_EXTENSION));

        ParkingSessionResponse response = service.history(ANA, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(response.displayStatus()).isEqualTo(SessionStatus.EXPIRED_PENDING_EXTENSION);
    }

    @Test
    void paymentsAreLoadedInOneQueryAndAttachedToTheirSession() {
        ParkingSession first = session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE);
        ParkingSession second = session(Instant.parse("2026-11-24T19:00:00Z"), SessionStatus.EXPIRED);
        givenHistory(first, second);
        ParkingOrder firstInitial = order(first, OrderType.INITIAL, "100.00", "GTX-1");
        ParkingOrder secondInitial = order(second, OrderType.INITIAL, "50.00", "GTX-2");
        ParkingOrder firstExtension = order(first, OrderType.EXTENSION, "40.00", "GTX-3");
        given(parkingOrderRepository.findAllBySessionIdInOrderByCreatedAtAsc(Set.of(first.getId(), second.getId())))
                .willReturn(List.of(firstInitial, secondInitial, firstExtension));

        List<ParkingSessionResponse> history = service.history(ANA, PageRequest.of(0, 20)).getContent();

        assertThat(history.get(0).payments()).extracting(PaymentLine::globalTransactionId)
                .containsExactly("GTX-1", "GTX-3");
        assertThat(history.get(1).payments()).extracting(PaymentLine::globalTransactionId)
                .containsExactly("GTX-2");
        PaymentLine line = history.get(0).payments().getFirst();
        assertThat(line.type()).isEqualTo(OrderType.INITIAL);
        assertThat(line.amount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(line.currency()).isEqualTo("RSD");
        assertThat(line.status()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void sessionWithoutOrdersHasNoPayments() {
        givenHistory(session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE));

        assertThat(service.history(ANA, PageRequest.of(0, 20)).getContent().getFirst().payments()).isEmpty();
    }

    @Test
    void paidAtIsSetOnlyForCompletedOrders() {
        ParkingSession session = session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE);
        givenHistory(session);
        ParkingOrder completed = order(session, OrderType.INITIAL, "100.00", "GTX-1");
        ParkingOrder pending = order(session, OrderType.EXTENSION, "40.00", null);
        pending.setStatus(OrderStatus.PENDING_PAYMENT);
        given(parkingOrderRepository.findAllBySessionIdInOrderByCreatedAtAsc(anyCollection()))
                .willReturn(List.of(completed, pending));

        List<PaymentLine> payments = service.history(ANA, PageRequest.of(0, 20)).getContent().getFirst().payments();

        assertThat(payments.get(0).paidAt()).isEqualTo("2026-11-24T19:30:05Z");
        assertThat(payments.get(1).paidAt()).isNull();
    }

    @Test
    void historyKeepsPageInformation() {
        Pageable pageable = PageRequest.of(1, 1);
        ParkingSession session = session(Instant.parse("2026-11-24T20:00:00Z"), SessionStatus.ACTIVE);
        given(parkingSessionRepository.findAllByUserIdOrderByStartAtDesc(ANA, pageable))
                .willReturn(new PageImpl<>(List.of(session), pageable, 3));

        Page<ParkingSessionResponse> page = service.history(ANA, pageable);

        assertThat(page.getNumber()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(1);
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    void emptyHistoryRunsNoPaymentQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        given(parkingSessionRepository.findAllByUserIdOrderByStartAtDesc(ANA, pageable)).willReturn(Page.empty(pageable));

        assertThat(service.history(ANA, pageable)).isEmpty();

        verify(parkingOrderRepository, never()).findAllBySessionIdInOrderByCreatedAtAsc(anyCollection());
    }

    // --- helpers ---

    private void givenHistory(ParkingSession... sessions) {
        Pageable pageable = PageRequest.of(0, 20);
        given(parkingSessionRepository.findAllByUserIdOrderByStartAtDesc(ANA, pageable))
                .willReturn(new PageImpl<>(List.of(sessions), pageable, sessions.length));
    }

    private ParkingSession session(Instant endAt, SessionStatus status) {
        ParkingSession session = entity(ParkingSession.class);
        given(session.getId()).willReturn(UUID.randomUUID());
        given(session.getZone()).willReturn(g1);
        given(session.getVehicle()).willReturn(vehicle);
        given(session.getStartAt()).willReturn(endAt.minusSeconds(3600));
        given(session.getEndAt()).willReturn(endAt);
        given(session.getStatus()).willReturn(status);
        given(session.getExtensionsCount()).willReturn(0);
        return session;
    }

    private static ParkingOrder order(ParkingSession session, OrderType type, String amount, String gtx) {
        return ParkingOrder.builder()
                .session(session)
                .type(type)
                .status(OrderStatus.COMPLETED)
                .amount(new BigDecimal(amount))
                .currency("RSD")
                .globalTransactionId(gtx)
                .updatedAt(Instant.parse("2026-11-24T19:30:05Z"))
                .build();
    }

    /** BaseEntity has no id setter, so entities with an id are mocks; lenient because not every test reads every field. */
    private static <T> T entity(Class<T> type) {
        return mock(type, withSettings().strictness(Strictness.LENIENT));
    }
}
