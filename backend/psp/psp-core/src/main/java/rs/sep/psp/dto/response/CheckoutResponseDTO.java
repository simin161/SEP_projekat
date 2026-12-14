package rs.sep.psp.dto.response;

import java.time.Instant;
import java.util.List;

public record CheckoutResponseDTO(
        String paymentId,
        String amount,
        String currency,
        String status,
        Instant expiresAt,
        List<CheckoutMethodDTO> methods,
        String lastAttemptStatus,
        String successUrl,
        String failedUrl
) {
}