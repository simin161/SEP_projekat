package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RegistryEventsListener {

    private final PluginRegistry pluginRegistry;

    @KafkaListener(topics = "${sep.kafka.registry-events-topic}",
            groupId = "${sep.kafka.registry-group-prefix}${sep.instance-id}",
            properties = "auto.offset.reset=latest")
    public void onRegistryEvent(String message, Acknowledgment acknowledgment) {
        log.info("Registry event received: {}", message);
        pluginRegistry.reload();
        acknowledgment.acknowledge();
    }
}
