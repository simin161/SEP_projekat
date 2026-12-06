package rs.sep.psp.dto.request;

import java.time.Instant;

public record WebhookEventDTO(
        String eventId,
        String type,
        String paymentId,
        String merchantOrderId,
        String amount,
        String currency,
        String globalTransactionId,
        Instant occurredAt
) {
}