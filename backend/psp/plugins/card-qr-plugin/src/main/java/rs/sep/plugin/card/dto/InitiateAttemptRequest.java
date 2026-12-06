package rs.sep.plugin.card.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import rs.sep.plugin.card.model.PaymentMethod;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * PSP core -> plug-in: zapocni pokusaj placanja (POST /api/v1/attempts, ugovor sekcija 1.1).
 *
 * @param attemptId      ID pokusaja iz PSP-a; ujedno kljuc idempotentnosti
 * @param amount         u originalnoj valuti, najvise 2 decimale (kolona NUMERIC(14,2))
 * @param bankMerchantId MERCHANT_ID kod banke za ovog klijenta (merchant_method.provider_merchant_id)
 * @param returnUrl      obavezan za CARD, za IPS_QR se ignorise
 */
public record InitiateAttemptRequest(
        @NotNull UUID attemptId,
        @NotNull PaymentMethod method,
        @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotBlank @Size(max = 255) String bankMerchantId,
        @Size(max = 2048) String returnUrl
) {

    @JsonIgnore
    @AssertTrue(message = "returnUrl is required for CARD")
    public boolean isReturnUrlPresentForCard() {
        return method != PaymentMethod.CARD || (returnUrl != null && !returnUrl.isBlank());
    }
}
