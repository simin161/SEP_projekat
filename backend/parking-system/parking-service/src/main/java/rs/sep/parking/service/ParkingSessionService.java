package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.dto.ParkingSessionResponse;
import rs.sep.parking.dto.ParkingSessionResponse.PaymentLine;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ParkingSessionService {

    private final ParkingSessionRepository parkingSessionRepository;
    private final ParkingOrderRepository parkingOrderRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ParkingSessionResponse> active(UUID userId) {
        Instant now = clock.instant();
        List<ParkingSession> sessions = parkingSessionRepository.findActive(userId, now);
        Map<UUID, List<PaymentLine>> payments = paymentsBySession(sessions);
        return sessions.stream()
                .map(session -> ParkingSessionResponse.from(session, payments.getOrDefault(session.getId(), List.of()), now))
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ParkingSessionResponse> history(UUID userId, Pageable pageable) {
        Instant now = clock.instant();
        Page<ParkingSession> sessions = parkingSessionRepository.findAllByUserIdOrderByStartAtDesc(userId, pageable);
        Map<UUID, List<PaymentLine>> payments = paymentsBySession(sessions.getContent());
        return sessions.map(session -> ParkingSessionResponse.from(session, payments.getOrDefault(session.getId(), List.of()), now));
    }

    /** One query for the orders of all the given sessions, instead of one per session. */
    private Map<UUID, List<PaymentLine>> paymentsBySession(Collection<ParkingSession> sessions) {
        if (sessions.isEmpty()) {
            return Map.of();
        }
        Set<UUID> sessionIds = sessions.stream().map(ParkingSession::getId).collect(Collectors.toSet());
        return parkingOrderRepository.findAllBySessionIdInOrderByCreatedAtAsc(sessionIds).stream()
                .collect(Collectors.groupingBy(order -> order.getSession().getId(),
                        Collectors.mapping(PaymentLine::from, Collectors.toList())));
    }
}
