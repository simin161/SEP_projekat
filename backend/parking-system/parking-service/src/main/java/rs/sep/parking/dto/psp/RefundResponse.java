package rs.sep.parking.dto.psp;

import java.math.BigDecimal;
import java.time.Instant;

/** Odgovor PSP-a na refundaciju. Status SUCCEEDED = novac je vracen kupcu. */
public record RefundResponse(String refundId,
                             String paymentId,
                             String merchantOrderId,
                             String status,
                             BigDecimal amount,
                             String currency,
                             Instant refundedAt) {
}
