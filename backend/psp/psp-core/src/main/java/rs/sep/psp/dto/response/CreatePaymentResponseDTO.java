package rs.sep.psp.dto.response;

import java.time.Instant;

public record CreatePaymentResponseDTO(
        String paymentId,
        String checkoutUrl,
        Instant expiresAt
) {
}