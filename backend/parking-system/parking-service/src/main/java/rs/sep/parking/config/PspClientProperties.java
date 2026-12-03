package rs.sep.parking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;


@ConfigurationProperties(prefix = "sep.psp-client")
public record PspClientProperties(String baseUrl, String merchantId, String apiSecret, String webhookSecret) {
}
