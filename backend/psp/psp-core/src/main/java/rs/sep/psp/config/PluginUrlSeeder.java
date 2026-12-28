package rs.sep.psp.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.repository.PluginRepository;

@Component
@RequiredArgsConstructor
public class PluginUrlSeeder implements CommandLineRunner {

    private final PluginRepository pluginRepository;

    @Value("${sep.card-qr-plugin-url}")
    private String cardQrUrl;

    @Value("${sep.paypal-plugin-url}")
    private String paypalUrl;

    @Value("${sep.crypto-plugin-url}")
    private String cryptoUrl;

    @Override
    @Transactional
    public void run(String... args) {
        updateUrl("card-qr", cardQrUrl);
        updateUrl("paypal", paypalUrl);
        updateUrl("crypto", cryptoUrl);
    }

    private void updateUrl(String code, String url) {
        Plugin plugin = pluginRepository.findByCode(code).orElseThrow();
        plugin.setBaseUrl(url);
    }
}