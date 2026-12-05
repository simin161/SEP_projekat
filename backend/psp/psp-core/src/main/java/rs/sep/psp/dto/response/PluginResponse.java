package rs.sep.psp.dto.response;

import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.PluginStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PluginResponse(UUID id, String code, String baseUrl, String certFingerprint, String version,
                             PluginStatus status, Instant registeredAt, List<String> methods) {

    public static PluginResponse of(Plugin plugin, List<String> methods) {
        return new PluginResponse(plugin.getId(), plugin.getCode(), plugin.getBaseUrl(),
                plugin.getMtlsCertFingerprint(), plugin.getVersion(), plugin.getStatus(), plugin.getRegisteredAt(),
                List.copyOf(methods));
    }
}
