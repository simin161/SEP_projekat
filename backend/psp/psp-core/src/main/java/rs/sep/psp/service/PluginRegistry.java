package rs.sep.psp.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.repository.PluginRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Component
public class PluginRegistry {

    private final PluginRepository pluginRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final Clock clock;
    private final String instanceId;

    private volatile Snapshot snapshot = new Snapshot(List.of(), Map.of(), null);

    public PluginRegistry(PluginRepository pluginRepository, PaymentMethodRepository paymentMethodRepository,
                          Clock clock, @Value("${sep.instance-id}") String instanceId) {
        this.pluginRepository = pluginRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.clock = clock;
        this.instanceId = instanceId;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadOnStartup() {
        reload();
    }

    @Scheduled(fixedDelayString = "${sep.registry.refresh-interval:60s}",
            initialDelayString = "${sep.registry.refresh-interval:60s}")
    public void refreshPeriodically() {
        reload();
    }

    public synchronized void reload() {
        Map<UUID, List<String>> methodsByPlugin = paymentMethodRepository.findAllByOrderByCodeAsc().stream()
                .filter(PaymentMethod::isActive)
                .collect(Collectors.groupingBy(method -> method.getPlugin().getId(),
                        Collectors.mapping(PaymentMethod::getCode, Collectors.toList())));
        List<RegisteredPlugin> plugins = pluginRepository.findAllByOrderByCodeAsc().stream()
                .map(plugin -> new RegisteredPlugin(plugin.getId(), plugin.getCode(), plugin.getBaseUrl(),
                        plugin.getStatus(), plugin.getVersion(),
                        List.copyOf(methodsByPlugin.getOrDefault(plugin.getId(), List.of()))))
                .toList();
        Map<String, RegisteredPlugin> byMethod = plugins.stream()
                .filter(plugin -> plugin.status() == PluginStatus.ACTIVE)
                .flatMap(plugin -> plugin.methods().stream().map(method -> Map.entry(method, plugin)))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        snapshot = new Snapshot(plugins, byMethod, Instant.now(clock));
        log.info("Plug-in registry loaded on {}: {} plug-ins, {} usable methods", instanceId, plugins.size(),
                byMethod.size());
    }

    public Optional<RegisteredPlugin> forMethod(String methodCode) {
        return Optional.ofNullable(snapshot.byMethod().get(methodCode));
    }

    public RegistryView view() {
        Snapshot current = snapshot;
        return new RegistryView(instanceId, current.loadedAt(), current.plugins());
    }

    public record RegisteredPlugin(UUID id, String code, String baseUrl, PluginStatus status, String version,
                                   List<String> methods) {
    }

    public record RegistryView(String instanceId, Instant loadedAt, List<RegisteredPlugin> plugins) {
    }

    private record Snapshot(List<RegisteredPlugin> plugins, Map<String, RegisteredPlugin> byMethod,
                            Instant loadedAt) {
    }
}
