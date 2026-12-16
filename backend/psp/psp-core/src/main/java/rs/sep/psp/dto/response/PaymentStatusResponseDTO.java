package rs.sep.psp.dto.response;

import java.time.Instant;

/**
 * What a merchant learns when it asks for the status of a payment. Amount is a string, as in the webhook.
 * {@code globalTransactionId} is null unless the payment succeeded.
 */
public record PaymentStatusResponseDTO(
        String paymentId,
        String merchantOrderId,
        String status,
        String amount,
        String currency,
        String globalTransactionId,
        Instant expiresAt
) {
}
