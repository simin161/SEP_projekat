package rs.sep.bank.refund;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Ishod refundacije. {@code globalTransactionId} je ID same refund transakcije u banci,
 * {@code paymentTransactionId} je ID placanja koje je vraceno.
 */
public record RefundResponse(
        String paymentId,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        String paymentTransactionId,
        Instant refundedAt
) {
}
