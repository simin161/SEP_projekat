package rs.sep.plugin.card.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.dto.AttemptResultEvent;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.OutboxEvent;
import rs.sep.plugin.card.repository.CallbackInboxRepository;
import rs.sep.plugin.card.repository.CardPaymentRepository;
import rs.sep.plugin.card.repository.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Upis konacnog ishoda od banke. Jedna transakcija, sve ili nista:
 * <ol>
 *   <li>callback_inbox: (attempt, status) prvi put? ako nije - ponovljen rezultat, kraj;</li>
 *   <li>card_payment: uslovni prelaz iz nekonacnog stanja u konacno;</li>
 *   <li>outbox_event: poruka za PSP (salje je korak 5).</li>
 * </ol>
 * Koriste je callback (CallbackService) i reconciler (korak 6). Ovde nema HTTP poziva, pa je
 * cela metoda jedna {@code @Transactional}.
 */
@Slf4j
@Service
public class PaymentResultService {

    /** Iz ovih stanja ishod sme da se upise. */
    static final Set<CardPaymentStatus> OPEN = EnumSet.of(CardPaymentStatus.INITIATED, CardPaymentStatus.PENDING,
            CardPaymentStatus.ERROR);

    public enum Result {
        /** stanje promenjeno, poruka u outbox-u */
        APPLIED,
        /** isti ishod je vec upisan (ponovljen callback, ili callback + reconciler) */
        DUPLICATE,
        /** banka jos nema ishod (PENDING) */
        NOT_FINAL,
        /** pokusaj je vec zatvoren DRUGIM ishodom - mora da ga pogleda covek */
        CONFLICT
    }

    private final CardPaymentRepository payments;
    private final CallbackInboxRepository inbox;
    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String topic;

    public PaymentResultService(CardPaymentRepository payments, CallbackInboxRepository inbox,
                                OutboxEventRepository outbox, JsonMapper jsonMapper, Clock clock,
                                @Value("${sep.kafka.attempt-results-topic}") String topic) {
        this.payments = payments;
        this.inbox = inbox;
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.topic = topic;
    }

    @Transactional
    public Result apply(UUID attemptId, BankPaymentResult result) {
        CardPaymentStatus to = finalStatus(result.status());
        if (to == null) {
            return Result.NOT_FINAL;
        }
        // Na mikrosekunde, kao Postgres: isto vreme u bazi i u Kafka poruci (occurredAt).
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        if (inbox.insertIfAbsent(attemptId, to.name(), result.globalTransactionId(), result.acquirerTimestamp(),
                now) == 0) {
            return Result.DUPLICATE;
        }

        int changed = payments.finish(attemptId, OPEN, to, result.globalTransactionId(), result.acquirerTimestamp(),
                now);
        CardPayment payment = payments.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("Attempt " + attemptId + " not found"));
        if (changed == 0) {
            // Npr. vec EXPIRED, a sad banka kaze SUCCEEDED. Ne prepisujemo; inbox red ostaje kao trag.
            log.error("Result conflict for attempt {} (stan {}): stored {}, bank says {}", attemptId,
                    payment.getStan(), payment.getStatus(), to);
            return Result.CONFLICT;
        }

        UUID eventId = UUID.randomUUID();
        AttemptResultEvent event = new AttemptResultEvent(eventId, attemptId, payment.getMethod(), to.name(),
                payment.getAmount(), payment.getCurrency(), payment.getStan(), payment.getPspTimestamp(),
                result.globalTransactionId(), result.acquirerTimestamp(), now);
        outbox.insert(eventId, attemptId, OutboxEvent.ATTEMPT_RESULT, topic, jsonMapper.writeValueAsString(event),
                now);
        log.info("Attempt {} (stan {}) -> {}", attemptId, payment.getStan(), to);
        return Result.APPLIED;
    }

    /** Status banke -> konacan status plug-ina; null ako ishod jos nije poznat. */
    static CardPaymentStatus finalStatus(String bankStatus) {
        if (bankStatus == null) {
            return null;
        }
        return switch (bankStatus) {
            case "SUCCEEDED" -> CardPaymentStatus.SUCCEEDED;
            case "FAILED" -> CardPaymentStatus.FAILED;
            case "EXPIRED" -> CardPaymentStatus.EXPIRED;
            default -> null;
        };
    }
}
