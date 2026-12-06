package rs.sep.plugin.card.dto;

import rs.sep.plugin.card.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Plug-in -> PSP: konacan rezultat pokusaja, Kafka tema psp.attempt-results, kljuc attemptId
 * (docs/student2/plugin-psp-ugovor.md, sekcija 3). Cuva se kao JSON u outbox_event.payload.
 *
 * @param eventId isti kao outbox_event.id; PSP po njemu moze da prepozna ponovljenu poruku
 * @param status  SUCCEEDED, FAILED, EXPIRED ili ERROR
 */
public record AttemptResultEvent(
        UUID eventId,
        UUID attemptId,
        PaymentMethod method,
        String status,
        BigDecimal amount,
        String currency,
        long stan,
        Instant pspTimestamp,
        String globalTransactionId,
        Instant acquirerTimestamp,
        Instant occurredAt
) {
}
