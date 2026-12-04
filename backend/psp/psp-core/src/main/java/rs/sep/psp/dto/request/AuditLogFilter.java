package rs.sep.psp.dto.request;

import rs.sep.psp.model.enums.AuditResult;

import java.time.Instant;
import java.util.UUID;

public record AuditLogFilter(UUID actor, String action, AuditResult result, Instant from, Instant to) {
}
