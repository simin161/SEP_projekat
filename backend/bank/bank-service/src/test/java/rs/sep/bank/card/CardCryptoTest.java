package rs.sep.bank.card;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CardCryptoTest {

    private static final String PAN = "4111111111111111";
    private static final String OTHER_PAN = "5555555555554444";

    /** 32 bajta iste vrednosti, Base64 (samo za test). */
    private static String key(int value) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) value);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static CardCrypto crypto(String enc, String hash, String cvv) {
        return new CardCrypto(new CardProperties("http://localhost", "link", new CardProperties.Keys(enc, hash, cvv),
                false));
    }

    private final CardCrypto crypto = crypto(key(1), key(2), key(3));

    @Test
    void encryptedPanDecryptsBack() {
        byte[] enc = crypto.encryptPan(PAN);

        assertThat(enc).hasSize(12 + PAN.length() + 16); // IV + sifrat + GCM tag
        assertThat(crypto.decryptPan(enc)).isEqualTo(PAN);
    }

    @Test
    void samePanEncryptsDifferentlyEachTime() {
        // Nasumican IV: dva sifrata istog PAN-a se ne mogu uporediti (za pretragu sluzi panHash).
        assertThat(crypto.encryptPan(PAN)).isNotEqualTo(crypto.encryptPan(PAN));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        byte[] enc = crypto.encryptPan(PAN);
        enc[enc.length - 20] ^= 1;

        assertThatThrownBy(() -> crypto.decryptPan(enc)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void otherKeyCannotDecrypt() {
        byte[] enc = crypto.encryptPan(PAN);

        assertThatThrownBy(() -> crypto(key(9), key(2), key(3)).decryptPan(enc))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void panHashMatchesIndependentHmacVector() {
        // openssl dgst -sha256 -mac HMAC -macopt hexkey:02..02 (32 bajta) nad "4111111111111111"
        assertThat(HexFormat.of().formatHex(crypto.panHash(PAN)))
                .isEqualTo("9ed8e3ce7d6ad7577f45367501aac088019ae3fe2543a38328b2ff5297c083d1");
    }

    @Test
    void panHashIsDeterministicAndKeyed() {
        assertThat(crypto.panHash(PAN)).isEqualTo(crypto.panHash(PAN));
        assertThat(crypto.panHash(PAN)).isNotEqualTo(crypto.panHash(OTHER_PAN));
        assertThat(crypto(key(1), key(8), key(3)).panHash(PAN)).isNotEqualTo(crypto.panHash(PAN));
    }

    @Test
    void cvvMatchesIndependentHmacVector() {
        // HMAC(03..03, "4111111111111111" + "1229" + "101") = 48aa57f5...; 0x48aa57f5 = 1219123189 -> 189
        assertThat(crypto.cvv(PAN, 12, 2029, "101")).isEqualTo("189");
    }

    @Test
    void cvvDependsOnEveryInput() {
        String cvv = crypto.cvv(PAN, 12, 2029, "101");

        assertThat(cvv).matches("\\d{3}").isEqualTo(crypto.cvv(PAN, 12, 2029, "101"));
        // Svaka promena daje (skoro sigurno) drugi CVV; za ova tri ulaza je provereno da se razlikuju.
        assertThat(crypto.cvv(OTHER_PAN, 12, 2029, "101")).isNotEqualTo(cvv);
        assertThat(crypto.cvv(PAN, 11, 2029, "101")).isNotEqualTo(cvv);
        assertThat(crypto.cvv(PAN, 12, 2029, "201")).isNotEqualTo(cvv);
        assertThat(crypto(key(1), key(2), key(7)).cvv(PAN, 12, 2029, "101")).isNotEqualTo(cvv);
    }

    @Test
    void invalidInputIsRejectedWithoutEchoingPan() {
        assertThatThrownBy(() -> crypto.panHash("4111 1111 1111 1111"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("4111");
        assertThatThrownBy(() -> crypto.cvv(PAN, 13, 2029, "101")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.cvv(PAN, 12, 29, "101")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.cvv(PAN, 12, 2029, "1a1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badKeysFailAtStartup() {
        assertThatThrownBy(() -> crypto(null, key(2), key(3))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> crypto("AQID", key(2), key(3))) // 3 bajta
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> crypto("not base64!", key(2), key(3))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> crypto(key(1), key(1), key(3)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("different");
    }
}
