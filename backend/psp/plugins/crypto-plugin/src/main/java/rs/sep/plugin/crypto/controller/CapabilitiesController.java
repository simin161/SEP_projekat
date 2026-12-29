package rs.sep.plugin.crypto.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class CapabilitiesController {

    public record Capabilities(List<String> methods, List<String> currencies, String version) {
    }

    private final Capabilities capabilities;

    public CapabilitiesController(@Value("${sep.capabilities.currencies}") List<String> currencies,
                                  @Value("${sep.capabilities.version}") String version) {
        this.capabilities = new Capabilities(List.of("CRYPTO"), List.copyOf(currencies), version);
    }

    @GetMapping("/capabilities")
    public Capabilities capabilities() {
        return capabilities;
    }
}
