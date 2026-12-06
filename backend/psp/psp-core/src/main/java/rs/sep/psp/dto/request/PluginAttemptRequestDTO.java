package rs.sep.psp.dto.request;

import java.math.BigDecimal;

public record PluginAttemptRequestDTO(
        String attemptId,
        String method,
        BigDecimal amount,
        String currency,
        String bankMerchantId,
        String returnUrl
) {
}