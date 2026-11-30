package rs.sep.psp.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    private static final String RFC_KEY_BASE32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
    private static final long NOW_SECONDS = 1_111_111_111L;
    private static final long NOW_STEP = NOW_SECONDS / TotpService.STEP_SECONDS;

    private final TotpService totp = new TotpService(Clock.fixed(Instant.ofEpochSecond(NOW_SECONDS), ZoneOffset.UTC));

    @Test
    void matchesTheRfc6238Sha1TestVectors() {
        assertThat(TotpService.code(RFC_KEY, 59 / 30)).isEqualTo("287082");
        assertThat(TotpService.code(RFC_KEY, 1_111_111_109L / 30)).isEqualTo("081804");
        assertThat(TotpService.code(RFC_KEY, 1_234_567_890L / 30)).isEqualTo("005924");
        assertThat(TotpService.code(RFC_KEY, 2_000_000_000L / 30)).isEqualTo("279037");
    }

    @Test
    void base32RoundTripsTheRfcKey() {
        assertThat(TotpService.base32Encode(RFC_KEY)).isEqualTo(RFC_KEY_BASE32);
        assertThat(TotpService.base32Decode(RFC_KEY_BASE32)).isEqualTo(RFC_KEY);
    }

    @Test
    void acceptsTheCurrentStepAndReturnsIt() {
        assertThat(totp.verify(RFC_KEY_BASE32, TotpService.code(RFC_KEY, NOW_STEP))).hasValue(NOW_STEP);
    }

    @Test
    void toleratesOneStepOfClockDriftEachWay() {
        assertThat(totp.verify(RFC_KEY_BASE32, TotpService.code(RFC_KEY, NOW_STEP - 1))).hasValue(NOW_STEP - 1);
        assertThat(totp.verify(RFC_KEY_BASE32, TotpService.code(RFC_KEY, NOW_STEP + 1))).hasValue(NOW_STEP + 1);
    }

    @Test
    void rejectsACodeTwoStepsOld() {
        assertThat(totp.verify(RFC_KEY_BASE32, TotpService.code(RFC_KEY, NOW_STEP - 2))).isEmpty();
    }

    @Test
    void rejectsMalformedCodes() {
        assertThat(totp.verify(RFC_KEY_BASE32, null)).isEmpty();
        assertThat(totp.verify(RFC_KEY_BASE32, "12345")).isEmpty();
        assertThat(totp.verify(RFC_KEY_BASE32, "abcdef")).isEmpty();
    }

    @Test
    void generatedSecretIs160BitsOfBase32() {
        String secret = totp.generateSecret();

        assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
        assertThat(totp.generateSecret()).isNotEqualTo(secret);
    }

    @Test
    void otpauthUriCarriesIssuerAccountAndSecret() {
        assertThat(totp.otpauthUri("admin@psp.local", RFC_KEY_BASE32)).isEqualTo(
                "otpauth://totp/PSP%3Aadmin%40psp.local?secret=" + RFC_KEY_BASE32
                        + "&issuer=PSP&algorithm=SHA1&digits=6&period=30");
    }
}
