package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.model.StatusChange;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.StatusChangeRepository;

import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StatusHistoryService {

    private final StatusChangeRepository statusChangeRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPaymentStatusChange(StatusEntityType type, UUID entityId, Enum<?> from, Enum<?> to, StatusReasons reason) {
        statusChangeRepository.save(StatusChange.builder()
                .entityType(type)
                .entityId(entityId)
                .fromStatus(from == null ? null : from.name())
                .toStatus(to.name())
                .reason(reason.name())
                .changedAt(clock.instant())
                .build());
    }
}
