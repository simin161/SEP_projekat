package rs.sep.bank.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record PaymentStatusRequestDTO(
        @NotBlank String merchantId,
        @NotNull Long stan,
        @NotNull Instant pspTimestamp
) {
}