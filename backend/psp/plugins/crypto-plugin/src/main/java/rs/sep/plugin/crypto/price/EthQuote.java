package rs.sep.plugin.crypto.price;

import java.math.BigDecimal;
import java.math.BigInteger;

public record EthQuote(BigInteger wei, BigDecimal ethPrice) {
}
