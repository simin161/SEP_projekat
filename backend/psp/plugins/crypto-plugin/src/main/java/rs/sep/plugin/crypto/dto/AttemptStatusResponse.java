package rs.sep.plugin.crypto.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record AttemptStatusResponse(
        UUID attemptId,
        String method,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId
) {
}
