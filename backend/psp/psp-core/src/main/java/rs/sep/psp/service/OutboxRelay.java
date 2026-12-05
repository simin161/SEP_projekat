package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.repository.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRelay {

    static final int BATCH_SIZE = 50;
    static final long SEND_TIMEOUT_SECONDS = 10;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${sep.outbox.relay-interval:1s}")
    @Transactional
    public void relay() {
        for (OutboxEvent event : outboxEventRepository.lockPendingKafkaEvents(BATCH_SIZE)) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getMessageKey(), jsonMapper.writeValueAsString(event.getPayload()))
                        .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.warn("Outbox relay paused: could not publish event {} to {}", event.getEventId(), event.getTopic());
                break;
            }
            event.setPublishedAt(Instant.now(clock));
        }
    }
}
