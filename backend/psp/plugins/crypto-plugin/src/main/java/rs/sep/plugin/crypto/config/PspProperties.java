package rs.sep.plugin.crypto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sep.psp")
public record PspProperties (String apiSecret) {}
