package rs.sep.bank.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import rs.sep.bank.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;

public record CreatePaymentFormRequestDTO(
        @NotBlank String merchantId,
        @NotNull @Positive BigDecimal amount,
        @NotBlank String currency,
        @NotNull Long stan,
        @NotNull Instant pspTimestamp,
        @NotNull PaymentMethod method,
        @Size(max = 2048) String returnUrl
) {
}