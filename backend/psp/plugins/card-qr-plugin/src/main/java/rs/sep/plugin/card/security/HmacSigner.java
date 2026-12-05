package rs.sep.plugin.card.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * HMAC-SHA256 potpis zahteva, ista sema kao u banci (rs.sep.bank.form.PspSignatureVerifier).
 *
 * <pre>
 * canonical   = METHOD + "\n" + PATH + "\n" + X-Timestamp + "\n" + hex(SHA-256(telo))
 * X-Signature = Base64(HMAC-SHA256(kljuc, canonical))
 * </pre>
 *
 * Potpisuje se tacan String tela koji ide na zicu, nikad Java objekat. Jedna instanca = jedan kljuc
 * (plug-in -> banka i PSP -> plug-in imaju razlicite kljuceve).
 */
public final class HmacSigner {

    public static final String TIMESTAMP_HEADER = "X-Timestamp";
    public static final String SIGNATURE_HEADER = "X-Signature";

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public HmacSigner(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("HMAC secret is not set");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    /** Potpis za POST zahtev. {@code timestamp} su Unix sekunde, isti String kao u zaglavlju X-Timestamp. */
    public String signPost(String path, String timestamp, String body) {
        return sign("POST", path, timestamp, body);
    }

    /** Potpis za bilo koji HTTP metod; za GET je telo prazan String. */
    public String sign(String method, String path, String timestamp, String body) {
        return sign(canonical(method, path, timestamp, body));
    }

    static String canonical(String method, String path, String timestamp, String body) {
        return method + "\n" + path + "\n" + timestamp + "\n" + sha256Hex(body);
    }

    static String sha256Hex(String body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String sign(String canonical) {
        try {
            // Mac nije thread-safe, zato nova instanca po pozivu (jeftino u poredjenju sa HTTP pozivom).
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
