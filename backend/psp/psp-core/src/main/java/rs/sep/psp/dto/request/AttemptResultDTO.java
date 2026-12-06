package rs.sep.psp.dto.request;

import java.math.BigDecimal;
import java.time.Instant;

public record AttemptResultDTO(
        String eventId,
        String attemptId,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        Instant occurredAt
) {
}