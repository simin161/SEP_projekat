package rs.sep.parking.dto.psp;

import java.time.Instant;

public record CreatePaymentResponse(String paymentId, String checkoutUrl, Instant expiresAt) {
}
