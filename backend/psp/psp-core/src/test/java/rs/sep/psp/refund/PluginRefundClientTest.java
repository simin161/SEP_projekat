package rs.sep.psp.refund;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class PluginRefundClientTest {

    private static final String SECRET = "dev-psp-plugin-secret-change-me";

    /** Potpis mora biti isti kakav plug-in racuna (HmacSigner): POST, putanja, vreme, hash tela. */
    @Test
    void signatureMatchesThePluginScheme() throws Exception {
        PluginRefundClient client = new PluginRefundClient(tools.jackson.databind.json.JsonMapper.builder().build(),
                Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC), SECRET);
        String body = "{\"refundId\":\"r\",\"attemptId\":\"a\"}";

        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(body.getBytes(StandardCharsets.UTF_8)));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = Base64.getEncoder().encodeToString(mac.doFinal(
                ("POST\n/api/v1/refunds\n1781431200\n" + hash).getBytes(StandardCharsets.UTF_8)));

        assertThat(client.sign("1781431200", body)).isEqualTo(expected);
    }
}
