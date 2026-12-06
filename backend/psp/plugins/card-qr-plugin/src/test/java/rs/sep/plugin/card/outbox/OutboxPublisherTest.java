package rs.sep.plugin.card.outbox;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import rs.sep.plugin.card.model.OutboxEvent;
import rs.sep.plugin.card.repository.OutboxEventRepository;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class OutboxPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-05T12:06:00Z");

    private OutboxEventRepository outbox;
    private KafkaTemplate<String, String> kafka;
    private OutboxPublisher publisher;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        outbox = mock(OutboxEventRepository.class);
        kafka = mock(KafkaTemplate.class);
        publisher = new OutboxPublisher(outbox, kafka, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC), 2, Duration.ofSeconds(1));
    }

    private static OutboxEvent event(UUID attemptId) {
        OutboxEvent event = new OutboxEvent();
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(event, "aggregateId", attemptId);
        ReflectionTestUtils.setField(event, "eventType", OutboxEvent.ATTEMPT_RESULT);
        ReflectionTestUtils.setField(event, "topic", "psp.attempt-results");
        ReflectionTestUtils.setField(event, "payload", "{\"attemptId\":\"" + attemptId + "\",\"status\":\"SUCCEEDED\"}");
        return event;
    }

    private static CompletableFuture<SendResult<String, String>> ok() {
        return CompletableFuture.completedFuture(null);
    }

    private static CompletableFuture<SendResult<String, String>> kafkaDown() {
        return CompletableFuture.failedFuture(new org.apache.kafka.common.errors.TimeoutException("Kafka down"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendsWithAttemptIdAsKeyAndMarksPublished() {
        UUID attempt = UUID.randomUUID();
        OutboxEvent event = event(attempt);
        given(outbox.lockNextBatch(2)).willReturn(List.of(event));
        given(kafka.send(any(ProducerRecord.class))).willReturn(ok());

        assertThat(publisher.publishBatch()).isEqualTo(1);

        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        ProducerRecord<String, String> record = sent.getValue();
        assertThat(record.topic()).isEqualTo("psp.attempt-results");
        assertThat(record.key()).isEqualTo(attempt.toString());
        assertThat(record.value()).isEqualTo(event.getPayload());
        assertThat(new String(record.headers().lastHeader("eventId").value(), StandardCharsets.UTF_8))
                .isEqualTo(event.getId().toString());
        assertThat(new String(record.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8))
                .isEqualTo("AttemptResult");
        verify(outbox).markPublished(event.getId(), NOW);
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaFailureCountsAttemptAndStopsTheBatch() {
        OutboxEvent first = event(UUID.randomUUID());
        OutboxEvent second = event(UUID.randomUUID());
        given(outbox.lockNextBatch(2)).willReturn(List.of(first, second));
        given(kafka.send(any(ProducerRecord.class))).willReturn(kafkaDown());

        assertThat(publisher.publishBatch()).isZero();

        verify(kafka, times(1)).send(any(ProducerRecord.class));
        verify(outbox).markFailedAttempt(first.getId());
        verify(outbox, never()).markPublished(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void synchronousSendFailureIsCountedNotThrown() {
        // Ovako se ponasa pravi KafkaTemplate kad je broker ugasen (provereno rucno): send() baci odmah.
        OutboxEvent event = event(UUID.randomUUID());
        given(outbox.lockNextBatch(2)).willReturn(List.of(event));
        given(kafka.send(any(ProducerRecord.class))).willThrow(new org.springframework.kafka.KafkaException(
                "Send failed", new org.apache.kafka.common.errors.TimeoutException("not present in metadata")));

        assertThat(publisher.publishBatch()).isZero();

        verify(outbox).markFailedAttempt(event.getId());
        verify(outbox, never()).markPublished(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void fullBatchesAreDrainedInOneRun() {
        given(outbox.lockNextBatch(2)).willReturn(
                List.of(event(UUID.randomUUID()), event(UUID.randomUUID())),
                List.of(event(UUID.randomUUID())));
        given(kafka.send(any(ProducerRecord.class))).willReturn(ok());

        publisher.publishPending();

        verify(outbox, times(2)).lockNextBatch(2);
        verify(kafka, times(3)).send(any(ProducerRecord.class));
    }

    @Test
    void emptyOutboxDoesNothing() {
        given(outbox.lockNextBatch(2)).willReturn(List.of());

        publisher.publishPending();

        verify(outbox, times(1)).lockNextBatch(2);
    }
}
