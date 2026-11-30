package rs.sep.bank.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentResultDTO(
        String paymentId,
        UUID transactionId,
        String status,
        BigDecimal amount,
        String currency,
        String message
) {
}