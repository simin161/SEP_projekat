package rs.sep.psp.dto.request;

import java.math.BigDecimal;
import java.time.Instant;

public record PluginAttemptRequestDTO(
        String attemptId,
        String method,
        BigDecimal amount,
        String currency,
        String bankMerchantId,
        String returnUrl,
        Instant expiresAt
) {
}
