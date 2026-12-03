package rs.sep.bank.dto;

import java.time.Instant;

public record PaymentCallbackDTO(
        String paymentId,
        String merchantId,
        long stan,
        Instant pspTimestamp,
        String status,
        String globalTransactionId,
        Instant acquirerTimestamp
) {
}