package rs.sep.plugin.crypto.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InitiateAttemptRequest(
        @NotNull UUID attemptId,
        @NotNull @Pattern(regexp = "CRYPTO") String method,
        @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
        @NotNull @Pattern(regexp = "RSD|EUR|USD") String currency,
        @NotBlank @Size(max = 255) String bankMerchantId,
        @Size(max = 2048) String returnUrl,
        @NotNull Instant expiresAt
) {
}
