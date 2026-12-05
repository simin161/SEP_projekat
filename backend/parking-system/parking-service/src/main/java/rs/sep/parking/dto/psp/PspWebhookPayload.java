package rs.sep.parking.dto.psp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The webhook body exactly as the PSP sends it (draft contract, to be confirmed with the PSP side).
 * {@code type} stays a string here, so unknown types can be told apart from malformed bodies.
 */
public record PspWebhookPayload(String eventId,
                                String type,
                                String paymentId,
                                String merchantOrderId,
                                BigDecimal amount,
                                String currency,
                                String globalTransactionId,
                                Instant occurredAt) {
}
