package rs.sep.plugin.card.bank;

import java.time.Instant;

/**
 * Banka -> plug-in, korak 6 (callback na POST /api/v1/bank/callbacks) i odgovor na proveru statusa.
 * Oblik po predlogu studenta 4; status je SUCCEEDED ili FAILED.
 */
public record BankPaymentResult(
        String paymentId,
        String merchantId,
        long stan,
        Instant pspTimestamp,
        String status,
        String globalTransactionId,
        Instant acquirerTimestamp
) {
}
