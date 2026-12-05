package rs.sep.psp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sep.kafka")
public record SepKafkaProperties(String attemptResultsTopic, String registryEventsTopic, String registryGroupPrefix) {
}
