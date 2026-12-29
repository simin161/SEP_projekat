package rs.sep.psp.client;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PluginClientTest {

    @Test
    void blankSecretStopsStartup() {
        assertThatThrownBy(() -> new PluginClient(JsonMapper.builder().build(), Clock.systemUTC(), " "))
                .isInstanceOf(IllegalStateException.class);
    }
}
