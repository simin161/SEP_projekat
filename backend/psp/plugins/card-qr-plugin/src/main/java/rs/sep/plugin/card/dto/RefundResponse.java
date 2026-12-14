package rs.sep.plugin.card.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Odgovor PSP-u. Status je SUCCEEDED kad je banka vratila novac. Iznos i valuta su kako ih je banka
 * vratila (za QR u EUR: dinari posle konverzije).
 */
public record RefundResponse(
        UUID refundId,
        UUID attemptId,
        String status,
        BigDecimal amount,
        String currency,
        String globalTransactionId,
        Instant refundedAt
) {
}
