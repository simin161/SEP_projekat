package rs.sep.plugin.card.dto;

import rs.sep.plugin.card.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * GET /api/v1/attempts/{attemptId} (ugovor sekcija 4): trenutno stanje pokusaja kod plug-ina.
 * Isti oblik kao Kafka poruka iz sekcije 3, bez eventId i occurredAt.
 *
 * @param status PENDING, SUCCEEDED, FAILED, EXPIRED ili ERROR
 */
public record AttemptStatusResponse(
        UUID attemptId,
        PaymentMethod method,
        String status,
        BigDecimal amount,
        String currency,
        long stan,
        Instant pspTimestamp,
        String globalTransactionId,
        Instant acquirerTimestamp
) {
}
