package rs.sep.psp.refund;

import jakarta.validation.constraints.NotBlank;

/**
 * Prodavac -> PSP: vrati novac za placanje. Salju se oba ID-ja: PSP proverava da placanje
 * {@code paymentId} pripada tom prodavcu i toj porudzbini.
 */
public record MerchantRefundRequest(
        @NotBlank String paymentId,
        @NotBlank String merchantOrderId
) {
}
