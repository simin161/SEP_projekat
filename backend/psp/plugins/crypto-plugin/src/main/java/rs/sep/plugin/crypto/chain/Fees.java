package rs.sep.plugin.crypto.chain;

import java.math.BigInteger;

public record Fees(BigInteger maxPriorityFee, BigInteger maxFee) {
}
