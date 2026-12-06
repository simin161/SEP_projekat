package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.config.SepKafkaProperties;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.repository.OutboxEventRepository;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OutboxService {

    public static final String PLUGIN_REGISTERED = "PluginRegistered";
    public static final String PLUGIN_DISABLED = "PluginDisabled";
    public static final String PLUGIN_ENABLED = "PluginEnabled";

    private final OutboxEventRepository outboxEventRepository;
    private final SepKafkaProperties kafkaProperties;

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent enqueue(String type, String topic, String messageKey, Map<String, Object> data) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(data);
        payload.put("eventId", eventId.toString());
        payload.put("type", type);
        return outboxEventRepository.save(OutboxEvent.builder()
                .eventId(eventId)
                .type(type)
                .topic(topic)
                .messageKey(messageKey)
                .payload(payload)
                .build());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent registryEvent(String type, Plugin plugin) {
        return enqueue(type, kafkaProperties.registryEventsTopic(), plugin.getCode(),
                Map.of("pluginId", plugin.getId().toString(), "code", plugin.getCode()));
    }
}
