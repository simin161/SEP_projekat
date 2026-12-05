package rs.sep.plugin.card.outbox;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.plugin.card.model.OutboxEvent;
import rs.sep.plugin.card.repository.OutboxEventRepository;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Salje poruke iz outbox_event u Kafku (ugovor plug-in -> PSP, sekcija 3).
 *
 * <p>Jedan krug: transakcija -> zakljucaj seriju neposlatih (SKIP LOCKED) -> za svaku posalji i SACEKAJ
 * potvrdu Kafke -> oznaci published_at -> commit. Ako plug-in padne posle slanja a pre commit-a, red
 * ostaje neposlat i poruka ode ponovo: isporuka je at-least-once, PSP odbacuje duplikate po attemptId.
 */
@Slf4j
@Component
public class OutboxPublisher {

    static final String EVENT_ID_HEADER = "eventId";
    static final String EVENT_TYPE_HEADER = "eventType";

    private final OutboxEventRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int batchSize;
    private final Duration sendTimeout;

    public OutboxPublisher(OutboxEventRepository outbox, KafkaTemplate<String, String> kafka,
                           PlatformTransactionManager transactionManager, Clock clock,
                           @Value("${sep.outbox.batch-size:50}") int batchSize,
                           @Value("${sep.outbox.send-timeout:15s}") Duration sendTimeout) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.batchSize = batchSize;
        this.sendTimeout = sendTimeout;
    }

    /** fixedDelay: sledeci krug pocinje tek kad prethodni zavrsi, pa se krugovi u jednoj instanci ne preklapaju. */
    @Scheduled(fixedDelayString = "${sep.outbox.poll-interval:1s}")
    public void publishPending() {
        Integer published;
        do {
            published = tx.execute(status -> publishBatch());
        } while (published != null && published == batchSize);
    }

    /** @return koliko je poruka poslato; manje od batchSize znaci "nema vise" ili "Kafka ne radi" */
    int publishBatch() {
        List<OutboxEvent> batch = outbox.lockNextBatch(batchSize);
        int published = 0;
        for (OutboxEvent event : batch) {
            try {
                kafka.send(toRecord(event)).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                // ExecutionException: Kafka je odbila / istekao delivery.timeout (future zavrsen greskom).
                // RuntimeException: send() puca ODMAH (KafkaException "Send failed") kad nema metadata za temu
                // posle max.block.ms, npr. broker ugasen. Bez ovoga bi ceo krug bio rollback-ovan bez traga.
                outbox.markFailedAttempt(event.getId());
                log.warn("Outbox event {} for attempt {} not published (attempt {}): {}", event.getId(),
                        event.getAggregateId(), event.getPublishAttempts() + 1, rootMessage(e));
                break; // Kafka verovatno ne radi; ostatak u sledecem krugu
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            outbox.markPublished(event.getId(), clock.instant());
            published++;
        }
        if (published > 0) {
            log.info("Published {} outbox event(s)", published);
        }
        return published;
    }

    static ProducerRecord<String, String> toRecord(OutboxEvent event) {
        // Kljuc = attemptId: sve poruke jednog pokusaja idu u istu particiju (redosled po pokusaju).
        ProducerRecord<String, String> record = new ProducerRecord<>(event.getTopic(),
                event.getAggregateId().toString(), event.getPayload());
        record.headers().add(EVENT_ID_HEADER, event.getId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EVENT_TYPE_HEADER, event.getEventType().getBytes(StandardCharsets.UTF_8));
        return record;
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
