package rs.sep.psp.refund;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * PSP -> plug-in: {@code POST /api/v1/refunds}. Isti HMAC potpis i kljuc kao za pokusaje (PluginClient),
 * ali sa timeout-ima: refundacija ide iz zahteva prodavca, koji ne sme da visi zauvek.
 * Greske (4xx/5xx/timeout) izlaze kao RestClientException; RefundService odlucuje sta znace.
 */
@Component
public class PluginRefundClient {

    static final String PATH = "/api/v1/refunds";

    public record Request(UUID refundId, UUID attemptId) {
    }

    public record Response(UUID refundId, UUID attemptId, String status) {
    }

    private final RestClient restClient;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final byte[] secret;

    public PluginRefundClient(JsonMapper jsonMapper, Clock clock,
                              @Value("${sep.plugins.card-qr.api-secret}") String secret) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        // Plug-in ceka banku, pa ovde ide malo duze.
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public Response refund(String baseUrl, Request request) {
        String body = jsonMapper.writeValueAsString(request);
        String timestamp = String.valueOf(clock.instant().getEpochSecond());

        String response = restClient.post()
                .uri(baseUrl + PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", sign(timestamp, body))
                .body(body)
                .retrieve()
                .body(String.class);

        return jsonMapper.readValue(response, Response.class);
    }

    String sign(String timestamp, String body) {
        try {
            String bodyHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
            String canonical = "POST\n" + PATH + "\n" + timestamp + "\n" + bodyHash;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
