package rs.sep.psp.refund;

import java.math.BigDecimal;
import java.time.Instant;

/** Odgovor prodavcu. Status SUCCEEDED = novac je vracen kupcu. Iznos je iznos placanja. */
public record MerchantRefundResponse(
        String refundId,
        String paymentId,
        String merchantOrderId,
        String status,
        BigDecimal amount,
        String currency,
        Instant refundedAt
) {
}
