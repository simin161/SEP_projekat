package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotNull;
import rs.sep.psp.model.enums.PluginStatus;

public record PluginStatusRequest(@NotNull PluginStatus status) {
}
