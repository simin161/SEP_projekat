package rs.sep.parking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "sep.jwt")
public record JwtProperties(String secret, Duration ttl) {
}
