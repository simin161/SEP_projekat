package rs.sep.plugin.crypto.wallet;

import org.bouncycastle.math.ec.ECPoint;
import org.bouncycastle.util.BigIntegers;
import org.springframework.stereotype.Component;
import org.web3j.crypto.Hash;
import org.web3j.crypto.Keys;
import org.web3j.crypto.Sign;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.Arrays;

@Component
public class XpubAddressDeriver {

    private static final String BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final int XPUB_LENGTH = 111;
    private static final int XPUB_VERSION = 0x0488B21E;

    private static final int PAYLOAD_BYTES = 78;
    private static final int CHECKSUM_BYTES = 4;
    private static final int CHAIN_CODE_START = 13;
    private static final int PUBLIC_KEY_START = 45;
    private static final int PUBLIC_KEY_BYTES = 33;

    private static final int EXTERNAL_CHAIN = 0;

    private record ExtendedKey(ECPoint point, byte[] chainCode) {
    }

    public String address(String xpub, int index) {
        if (index < 0) {
            throw new IllegalArgumentException("Index must not be negative");
        }
        ExtendedKey child = deriveChild(deriveChild(parse(xpub), EXTERNAL_CHAIN), index);
        BigInteger publicKey = Sign.publicFromPoint(child.point().getEncoded(false));
        return Keys.toChecksumAddress(Keys.getAddress(publicKey));
    }

    private static ExtendedKey parse(String xpub) {
        byte[] raw = decodeBase58(xpub);
        byte[] payload = Arrays.copyOf(raw, PAYLOAD_BYTES);
        byte[] checksum = Arrays.copyOfRange(raw, PAYLOAD_BYTES, raw.length);
        byte[] expected = Arrays.copyOf(Hash.sha256(Hash.sha256(payload)), CHECKSUM_BYTES);
        if (!Arrays.equals(checksum, expected)) {
            throw new InvalidXpubException("Extended key has a wrong checksum");
        }
        if (ByteBuffer.wrap(payload).getInt() != XPUB_VERSION) {
            throw new InvalidXpubException("Extended key is not a public key (xpub)");
        }
        byte[] chainCode = Arrays.copyOfRange(payload, CHAIN_CODE_START, PUBLIC_KEY_START);
        byte[] publicKey = Arrays.copyOfRange(payload, PUBLIC_KEY_START, PAYLOAD_BYTES);
        try {
            return new ExtendedKey(Sign.CURVE_PARAMS.getCurve().decodePoint(publicKey), chainCode);
        } catch (IllegalArgumentException e) {
            throw new InvalidXpubException("Extended key does not hold a valid public key");
        }
    }

    private static ExtendedKey deriveChild(ExtendedKey parent, int index) {
        byte[] data = ByteBuffer.allocate(PUBLIC_KEY_BYTES + Integer.BYTES)
                .put(parent.point().getEncoded(true))
                .putInt(index)
                .array();
        byte[] hash = Hash.hmacSha512(parent.chainCode(), data);
        BigInteger offset = new BigInteger(1, Arrays.copyOf(hash, 32));
        byte[] chainCode = Arrays.copyOfRange(hash, 32, 64);

        ECPoint point = Sign.CURVE_PARAMS.getG().multiply(offset).add(parent.point()).normalize();
        if (offset.compareTo(Sign.CURVE_PARAMS.getN()) >= 0 || point.isInfinity()) {
            throw new IllegalStateException("No key exists at index " + index);
        }
        return new ExtendedKey(point, chainCode);
    }

    private static byte[] decodeBase58(String text) {
        if (text == null || text.length() != XPUB_LENGTH) {
            throw new InvalidXpubException("Extended key must have " + XPUB_LENGTH + " characters");
        }
        BigInteger value = BigInteger.ZERO;
        for (char character : text.toCharArray()) {
            int digit = BASE58.indexOf(character);
            if (digit < 0) {
                throw new InvalidXpubException("Extended key is not valid Base58");
            }
            value = value.multiply(BigInteger.valueOf(BASE58.length())).add(BigInteger.valueOf(digit));
        }
        if (value.bitLength() > (PAYLOAD_BYTES + CHECKSUM_BYTES) * Byte.SIZE) {
            throw new InvalidXpubException("Extended key is too long");
        }
        return BigIntegers.asUnsignedByteArray(PAYLOAD_BYTES + CHECKSUM_BYTES, value);
    }
}
