package rs.sep.plugin.crypto.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID refundId,
        UUID attemptId,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        Instant refundedAt
) {
}
