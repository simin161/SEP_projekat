package rs.sep.plugin.crypto.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AttemptResultEvent(
        UUID eventId,
        UUID attemptId,
        String method,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        Instant occurredAt
) {
}
