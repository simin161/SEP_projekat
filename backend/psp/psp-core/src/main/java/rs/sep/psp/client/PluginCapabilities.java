package rs.sep.psp.client;

import java.util.List;

public record PluginCapabilities(List<String> methods, List<String> currencies, String version) {
}
