package rs.sep.plugin.crypto.wallet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.web3j.crypto.Bip32ECKeyPair;
import org.web3j.crypto.Keys;
import org.web3j.crypto.MnemonicUtils;

import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class XpubAddressDeriverTest {

    private static final String PUBLIC_TEST_PHRASE = "test test test test test test test test test test test junk";
    private static final String XPUB = "xpub6Ce9NcJvTk36xtLSrJLZqE7wtgA5deCeYs7rSQtreh4cj6ByPtrg9sD7V2FNFLPnf8heNP3FGkeV9qwfzvZNSd54JoNXVsXFYSYwHsnJxqP";
    private static final String BIP32_TEST_XPRV = "xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHi";

    private final XpubAddressDeriver deriver = new XpubAddressDeriver();

    @Test
    void derivesKnownAddresses() {
        assertThat(IntStream.range(0, 3).mapToObj(i -> deriver.address(XPUB, i))).containsExactly(
                "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
                "0x3C44CdDdB6a900fa2b585dd299e03d12FA4293BC");
    }

    @Test
    void privateKeyOfTheMerchantOpensEveryDerivedAddress() {
        Bip32ECKeyPair master = Bip32ECKeyPair.generateKeyPair(MnemonicUtils.generateSeed(PUBLIC_TEST_PHRASE, ""));
        Bip32ECKeyPair external = Bip32ECKeyPair.deriveKeyPair(master, new int[]{
                44 | Bip32ECKeyPair.HARDENED_BIT, 60 | Bip32ECKeyPair.HARDENED_BIT, Bip32ECKeyPair.HARDENED_BIT, 0});

        IntStream.concat(IntStream.range(0, 200), IntStream.of(65_536, Integer.MAX_VALUE)).forEach(index -> {
            Bip32ECKeyPair child = Bip32ECKeyPair.deriveKeyPair(external, new int[]{index});
            assertThat(deriver.address(XPUB, index))
                    .isEqualTo(Keys.toChecksumAddress(Keys.getAddress(child)));
        });
    }

    @Test
    void rejectsXpubWithChangedCharacter() {
        String changed = XPUB.replace("Ce9N", "Ce8N");

        assertThatThrownBy(() -> deriver.address(changed, 0)).isInstanceOf(InvalidXpubException.class)
                .hasMessageContaining("checksum");
    }

    @Test
    void rejectsPrivateExtendedKey() {
        assertThatThrownBy(() -> deriver.address(BIP32_TEST_XPRV, 0)).isInstanceOf(InvalidXpubException.class)
                .hasMessage("Extended key is not a public key (xpub)")
                .hasNoCause();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "PARKING-001"})
    void rejectsMerchantIdThatIsNotXpub(String value) {
        assertThatThrownBy(() -> deriver.address(value, 0)).isInstanceOf(InvalidXpubException.class);
    }

    @Test
    void rejectsCharacterOutsideBase58() {
        String changed = XPUB.substring(0, XPUB.length() - 1) + "0";

        assertThatThrownBy(() -> deriver.address(changed, 0)).isInstanceOf(InvalidXpubException.class);
    }

    @Test
    void rejectsNegativeIndex() {
        assertThatThrownBy(() -> deriver.address(XPUB, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
