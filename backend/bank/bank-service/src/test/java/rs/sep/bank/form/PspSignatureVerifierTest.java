package rs.sep.bank.form;

import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PspSignatureVerifierTest {

    @Test
    void blankSecretStopsStartup() {
        assertThatThrownBy(() -> new PspSignatureVerifier(" ", Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }
}
