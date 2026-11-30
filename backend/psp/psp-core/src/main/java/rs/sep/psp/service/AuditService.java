package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.AuditLog;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.repository.AuditLogRepository;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(UUID actorUserId, ActorType actorType, AuditAction action, String entityType, String entityId,
                    AuditResult result, String sourceIp, Map<String, Object> details) {
        auditLogRepository.save(AuditLog.builder()
                .actorUserId(actorUserId)
                .actorType(actorType)
                .action(action.name())
                .entityType(entityType)
                .entityId(entityId)
                .result(result)
                .sourceIp(sourceIp)
                .details(details)
                .build());
    }
}
