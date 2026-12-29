package rs.sep.psp.client;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.util.EncryptionService;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

@Component
@RequiredArgsConstructor
public class WebhookClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final RestClient restClient = createRestClient();
    private final MerchantSignature merchantSignature;
    private final EncryptionService encryptionService;
    private final Clock clock;

    public void deliver(Merchant merchant, String eventId, String body) {
        String secret = encryptionService.decrypt(merchant.getApiSecretEnc());
        String path = URI.create(merchant.getWebhookUrl()).getPath();
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = merchantSignature.sign(secret, path, timestamp, eventId, body);

        ResponseEntity<Void> response = restClient.post()
                .uri(merchant.getWebhookUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", timestamp)
                .header("X-Nonce", eventId)
                .header("X-Signature", signature)
                .body(body)
                .retrieve()
                .toBodilessEntity();
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new RestClientException("Merchant answered " + response.getStatusCode());
        }
    }

    private static RestClient createRestClient() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return RestClient.builder().requestFactory(requestFactory).build();
    }
}
