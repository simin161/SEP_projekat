package rs.sep.plugin.card.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;

/**
 * Provera HMAC potpisa na zahtevima PSP core -> plug-in (docs/student2/plugin-psp-ugovor.md, sekcija 2).
 * Ista sema kao plug-in -> banka, ali drugi kljuc.
 */
@Component
@EnableConfigurationProperties(PspProperties.class)
public class PspRequestVerifier {

    /** Zahtev stariji (ili "mladji") od 5 minuta se odbija: zastita od ponovnog slanja snimljenog zahteva. */
    static final long MAX_AGE_SECONDS = 300;

    private final HmacSigner signer;
    private final Clock clock;

    public PspRequestVerifier(PspProperties properties, Clock clock) {
        this.signer = new HmacSigner(properties.apiSecret());
        this.clock = clock;
    }

    /**
     * @param path      putanja bez hosta i query-ja, tacno kako je stigla (npr. /api/v1/attempts)
     * @param timestamp zaglavlje X-Timestamp (Unix sekunde)
     * @param signature zaglavlje X-Signature
     * @param body      telo tacno kako je stiglo; za GET prazan String
     */
    public boolean isValid(String method, String path, String timestamp, String signature, String body) {
        if (timestamp == null || signature == null) {
            return false;
        }
        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(clock.instant().getEpochSecond() - sentAt) > MAX_AGE_SECONDS) {
            return false;
        }
        String expected = signer.sign(method, path, timestamp, body == null ? "" : body);
        // Poredjenje u konstantnom vremenu: ne otkriva koliko je pocetnih znakova potpisa tacno.
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }
}
