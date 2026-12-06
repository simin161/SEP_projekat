package rs.sep.psp.dto.response;

import rs.sep.psp.model.AuditLog;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditResult;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLogResponse(long id, Instant createdAt, UUID actorUserId, String actorEmail, ActorType actorType,
                               String action, String entityType, String entityId, AuditResult result,
                               String sourceIp, Map<String, Object> details) {

    public static AuditLogResponse of(AuditLog entry, String actorEmail) {
        return new AuditLogResponse(entry.getId(), entry.getCreatedAt(), entry.getActorUserId(), actorEmail,
                entry.getActorType(), entry.getAction(), entry.getEntityType(), entry.getEntityId(),
                entry.getResult(), entry.getSourceIp(), entry.getDetails());
    }
}
