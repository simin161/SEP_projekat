package rs.sep.plugin.crypto.chain;

import java.math.BigInteger;

public record Transfer(String txHash, String from, String to, BigInteger wei) {
}
