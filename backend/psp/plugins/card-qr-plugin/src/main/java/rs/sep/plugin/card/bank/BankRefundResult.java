package rs.sep.plugin.card.bank;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Odgovor banke na POST /api/psp/refunds. {@code globalTransactionId} je ID refund transakcije,
 * {@code paymentTransactionId} ID placanja koje je vraceno.
 */
public record BankRefundResult(
        String paymentId,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        String paymentTransactionId,
        Instant refundedAt
) {
}
