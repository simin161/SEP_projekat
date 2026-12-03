package rs.sep.plugin.card.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import rs.sep.plugin.card.model.PaymentMethod;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * PSP core -> plug-in: zapocni pokusaj placanja (POST /api/v1/attempts).
 *
 * @param bankMerchantId MERCHANT_ID kod banke za ovog klijenta (merchant_method.provider_merchant_id)
 */
public record InitiateAttemptRequest(
        @NotNull UUID attemptId,
        @NotNull PaymentMethod method,
        @NotNull @Positive BigDecimal amount,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotBlank String bankMerchantId
) {
}
