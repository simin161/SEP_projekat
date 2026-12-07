package rs.sep.psp.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import rs.sep.psp.dto.request.WebhookEventDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.util.EncryptionService;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Clock;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookClient {

    private final RestClient restClient = RestClient.create();
    private final MerchantSignature merchantSignature;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public void send(Payment payment, String type) {
        Merchant merchant = payment.getMerchant();
        String eventId = UUID.randomUUID().toString();

        WebhookEventDTO event = new WebhookEventDTO(
                eventId,
                type,
                payment.getId().toString(),
                payment.getMerchantOrderId(),
                payment.getAmount().toPlainString(),
                payment.getCurrency(),
                payment.getGlobalTransactionId(),
                clock.instant()
        );
        String body = jsonMapper.writeValueAsString(event);

        String secret = encryptionService.decrypt(merchant.getApiSecretEnc());
        String path = URI.create(merchant.getWebhookUrl()).getPath();
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = merchantSignature.sign(secret, path, timestamp, eventId, body);

        try {
            restClient.post()
                    .uri(merchant.getWebhookUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Timestamp", timestamp)
                    .header("X-Nonce", eventId)
                    .header("X-Signature", signature)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Webhook {} sent for payment {}", type, payment.getId());
        } catch (RestClientException e) {
            log.error("Webhook {} failed for payment {}", type, payment.getId(), e);
        }
    }
}