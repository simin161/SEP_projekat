package rs.sep.plugin.crypto.wallet;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentUriTest {

    private static final String ADDRESS = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266";

    @Test
    void writesAddressChainAndWei() {
        assertThat(PaymentUri.of(ADDRESS, 11155111L, new BigInteger("670000000000000")))
                .isEqualTo("ethereum:" + ADDRESS + "@11155111?value=670000000000000");
    }

    @Test
    void largeAmountHasNoExponent() {
        assertThat(PaymentUri.of(ADDRESS, 11155111L, BigInteger.TEN.pow(24)))
                .endsWith("?value=1000000000000000000000000");
    }
}
