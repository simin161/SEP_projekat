package rs.sep.bank.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

//cita tajnu i trajanje tokena iz app.yml
@ConfigurationProperties("sep.jwt")
public record JwtProperties(String secret, Duration ttl) {
}