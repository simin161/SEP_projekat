package rs.sep.psp.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import rs.sep.psp.dto.request.PluginAttemptRequestDTO;
import rs.sep.psp.dto.response.PluginAttemptResponseDTO;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class PluginClient {

    private static final String PATH = "/api/v1/attempts";

    private final RestClient restClient = RestClient.create();
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String secret;

    public PluginClient(JsonMapper jsonMapper, Clock clock,
                        @Value("${sep.plugins.card-qr.api-secret}") String secret) {
        if (secret.isBlank()) {
            throw new IllegalStateException("sep.plugins.card-qr.api-secret is not set");
        }
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.secret = secret;
    }

    public PluginAttemptResponseDTO sendAttempt(String baseUrl, PluginAttemptRequestDTO request) {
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

        return jsonMapper.readValue(response, PluginAttemptResponseDTO.class);
    }

    private String sign(String timestamp, String body) {
        try {
            String bodyHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
            String canonical = "POST\n" + PATH + "\n" + timestamp + "\n" + bodyHash;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}