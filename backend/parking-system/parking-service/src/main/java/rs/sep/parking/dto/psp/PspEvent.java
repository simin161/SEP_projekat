package rs.sep.parking.dto.psp;

import rs.sep.parking.model.enums.PspEventType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A verified, validated PSP event that parking acts on. {@code globalTransactionId} is null unless the
 * payment succeeded; amount and currency are what the PSP reports, to be checked against the order.
 */
public record PspEvent(String eventId,
                       PspEventType type,
                       String paymentId,
                       String merchantOrderId,
                       BigDecimal amount,
                       String currency,
                       String globalTransactionId,
                       Instant occurredAt) {
}
