package rs.sep.psp.service;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.repository.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
    private final OutboxRelay relay = new OutboxRelay(repository, kafkaTemplate, JsonMapper.builder().build(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void publishesPendingEventsWithTheirKeyAndMarksThem() {
        OutboxEvent event = event("payoneer");
        given(repository.lockPendingKafkaEvents(OutboxRelay.BATCH_SIZE)).willReturn(List.of(event));
        given(kafkaTemplate.send(any(), any(), any())).willReturn(sent());

        relay.relay();

        verify(kafkaTemplate).send(eq("psp.registry-events"), eq("payoneer"), eq("{\"code\":\"payoneer\"}"));
        assertThat(event.getPublishedAt()).isEqualTo(NOW);
    }

    @Test
    void stopsAtTheFirstFailureAndLeavesTheRestPending() {
        OutboxEvent first = event("a");
        OutboxEvent second = event("b");
        OutboxEvent third = event("c");
        given(repository.lockPendingKafkaEvents(OutboxRelay.BATCH_SIZE)).willReturn(List.of(first, second, third));
        given(kafkaTemplate.send(any(), eq("a"), any())).willReturn(sent());
        given(kafkaTemplate.send(any(), eq("b"), any()))
                .willReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        relay.relay();

        assertThat(first.getPublishedAt()).isEqualTo(NOW);
        assertThat(second.getPublishedAt()).isNull();
        assertThat(third.getPublishedAt()).isNull();
        verify(kafkaTemplate, never()).send(any(), eq("c"), any());
    }

    private static CompletableFuture<SendResult<String, String>> sent() {
        return CompletableFuture.completedFuture(null);
    }

    private static OutboxEvent event(String key) {
        return OutboxEvent.builder().eventId(UUID.randomUUID()).type("PluginRegistered").topic("psp.registry-events")
                .messageKey(key).payload(Map.of("code", key)).build();
    }
}
