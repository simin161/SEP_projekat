package rs.sep.parking.dto.psp;

import java.math.BigDecimal;
import java.time.Instant;

/** The PSP's answer to "what happened to the payment of this order?". */
public record PaymentStatusResponse(String paymentId,
                                    String merchantOrderId,
                                    String status,
                                    BigDecimal amount,
                                    String currency,
                                    String globalTransactionId,
                                    Instant expiresAt) {
}
