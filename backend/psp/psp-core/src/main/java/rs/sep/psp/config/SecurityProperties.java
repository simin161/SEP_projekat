package rs.sep.psp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "sep.security")
public record SecurityProperties(String encryptionKey, Duration sessionTtl, SuperAdmin superAdmin) {

    public record SuperAdmin(String email, String password) {
    }
}
