package rs.sep.psp.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import rs.sep.psp.config.SepKafkaProperties;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.repository.OutboxEventRepository;

import java.lang.reflect.Field;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxServiceTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxService service = new OutboxService(repository,
            new SepKafkaProperties("psp.attempt-results", "psp.registry-events", "psp-registry-"));

    @Test
    void registryEventGoesToTheRegistryTopicKeyedByPluginCode() throws Exception {
        Plugin plugin = Plugin.builder().code("payoneer").build();
        Field id = BaseEntity.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(plugin, UUID.randomUUID());

        service.registryEvent(OutboxService.PLUGIN_REGISTERED, plugin);

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(saved.capture());
        OutboxEvent event = saved.getValue();
        assertThat(event.getTopic()).isEqualTo("psp.registry-events");
        assertThat(event.getMessageKey()).isEqualTo("payoneer");
        assertThat(event.getType()).isEqualTo("PluginRegistered");
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getPayload())
                .containsEntry("eventId", event.getEventId().toString())
                .containsEntry("type", "PluginRegistered")
                .containsEntry("pluginId", plugin.getId().toString())
                .containsEntry("code", "payoneer");
    }
}
