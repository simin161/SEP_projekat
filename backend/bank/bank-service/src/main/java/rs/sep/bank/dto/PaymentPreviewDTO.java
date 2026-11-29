package rs.sep.bank.dto;

import java.math.BigDecimal;

public record PaymentPreviewDTO(
        String paymentId,
        String recipientName,
        String recipientAccount,
        BigDecimal amount,
        String currency,
        String purpose
) {
}