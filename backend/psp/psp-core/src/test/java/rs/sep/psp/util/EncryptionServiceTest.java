package rs.sep.psp.util;

import org.junit.jupiter.api.Test;
import rs.sep.psp.config.SecurityProperties;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EncryptionServiceTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString(new byte[]{
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
            17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32});

    private final EncryptionService service = serviceWithKey(KEY);

    @Test
    void decryptReturnsTheEncryptedText() {
        byte[] stored = service.encrypt("api-secret-value");

        assertThat(service.decrypt(stored)).isEqualTo("api-secret-value");
    }

    @Test
    void sameTextEncryptsDifferentlyEachTime() {
        assertThat(service.encrypt("same")).isNotEqualTo(service.encrypt("same"));
    }

    @Test
    void storedValueDoesNotContainThePlaintext() {
        byte[] stored = service.encrypt("visible-secret");

        assertThat(new String(stored)).doesNotContain("visible-secret");
    }

    @Test
    void tamperedCiphertextIsRejected() {
        byte[] stored = service.encrypt("api-secret-value");
        stored[stored.length - 1] ^= 1;

        assertThatThrownBy(() -> service.decrypt(stored)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrongKeyCannotDecrypt() {
        byte[] stored = service.encrypt("api-secret-value");

        assertThatThrownBy(() -> serviceWithKey(OTHER_KEY).decrypt(stored)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingKeyFailsAtStartup() {
        assertThatThrownBy(() -> serviceWithKey("")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void keyOfWrongLengthFailsAtStartup() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> serviceWithKey(shortKey)).isInstanceOf(IllegalStateException.class);
    }

    private static EncryptionService serviceWithKey(String key) {
        return new EncryptionService(new SecurityProperties(key, null, null));
    }
}
