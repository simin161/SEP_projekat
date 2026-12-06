package rs.sep.plugin.card.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.plugin.card.model.PaymentMethod;

import java.util.Arrays;
import java.util.List;

/**
 * Ugovor registra plug-inova u PSP-u (PluginCapabilitiesClient): GET {baseUrl}/capabilities.
 * PSP ga zove pri registraciji plug-ina, bez potpisa; odgovor nije poverljiv.
 */
@RestController
public class CapabilitiesController {

    /** Oblik koji ocekuje rs.sep.psp.client.PluginCapabilities. */
    public record Capabilities(List<String> methods, List<String> currencies, String version) {
    }

    private final Capabilities capabilities;

    public CapabilitiesController(@Value("${sep.capabilities.currencies:RSD,EUR,USD}") List<String> currencies,
                                  @Value("${sep.capabilities.version:0.1.0}") String version) {
        List<String> methods = Arrays.stream(PaymentMethod.values()).map(Enum::name).toList();
        this.capabilities = new Capabilities(methods, List.copyOf(currencies), version);
    }

    @GetMapping("/capabilities")
    public Capabilities capabilities() {
        return capabilities;
    }
}
