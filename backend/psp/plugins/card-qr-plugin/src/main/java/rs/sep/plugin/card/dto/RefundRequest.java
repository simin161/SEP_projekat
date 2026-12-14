package rs.sep.plugin.card.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * PSP -> plug-in: vrati novac za uspesan pokusaj. {@code refundId} je ID refundacije u PSP-u
 * (cuva se kao trag); ponovljen zahtev za isti pokusaj vraca istu refundaciju.
 */
public record RefundRequest(
        @NotNull UUID refundId,
        @NotNull UUID attemptId
) {
}
