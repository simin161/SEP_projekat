package rs.sep.bank.dto;

import rs.sep.bank.model.enums.PaymentMethod;

import java.time.Instant;

public record PaymentFormResponseDTO(
        String paymentId,
        PaymentMethod method,
        Instant expiresAt,
        String qrText,
        String qrImage,
        String paymentUrl
) {
}