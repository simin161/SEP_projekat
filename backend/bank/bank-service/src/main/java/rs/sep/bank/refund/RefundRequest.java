package rs.sep.bank.refund;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Plug-in -> banka: vrati novac za placanje. Placanje se trazi istim kljucem kao status
 * (MERCHANT_ID + STAN + PSP_TIMESTAMP). Iznos se ne salje: vraca se cela rezervacija, u valuti
 * u kojoj je skinuta (za QR u EUR to su dinari posle konverzije).
 */
public record RefundRequest(
        @NotBlank String merchantId,
        @NotNull Long stan,
        @NotNull Instant pspTimestamp
) {
}
