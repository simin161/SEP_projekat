package rs.sep.plugin.crypto.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class CryptoPropertiesTest {

    @Test
    void secretsAreNotPrinted() {
        CryptoProperties properties = new CryptoProperties("https://rpc.example/rpc-key", 11155111L, 3,
                Duration.ofMinutes(2), Duration.ofMinutes(1), "refund-key");

        assertThat(properties.toString())
                .contains("11155111")
                .doesNotContain("refund-key")
                .doesNotContain("rpc-key");
    }
}
