package rs.sep.plugin.crypto.wallet;

import java.math.BigInteger;

public final class PaymentUri {

    private PaymentUri() {
    }

    public static String of(String address, long chainId, BigInteger wei) {
        return "ethereum:" + address + "@" + chainId + "?value=" + wei;
    }
}
