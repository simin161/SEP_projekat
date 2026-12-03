package rs.sep.parking.support;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import rs.sep.parking.common.components.HmacSigner;
import rs.sep.parking.common.components.WebhookAuthenticator;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public final class PspWebhookSigner {

    public static final String TEST_WEBHOOK_SECRET = "test-webhook-secret";

    private static final HmacSigner SIGNER = new HmacSigner();

    private PspWebhookSigner() {
    }

    public static MockHttpServletRequestBuilder signed(String json, String eventId, Instant sentAt) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        long timestamp = sentAt.getEpochSecond();
        String signature = SIGNER.sign(TEST_WEBHOOK_SECRET, "POST", WebhookAuthenticator.PATH, timestamp, eventId, body);
        return post(WebhookAuthenticator.PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", Long.toString(timestamp))
                .header("X-Nonce", eventId)
                .header("X-Signature", signature)
                .content(body);
    }

    public static String event(String eventId, String type, String merchantOrderId, String amount) {
        return """
                {"eventId":"%s","type":"%s","paymentId":"p-1","merchantOrderId":"%s","amount":"%s","currency":"RSD",\
                "globalTransactionId":"gtx-1","occurredAt":"2026-11-24T19:35:00Z"}""".formatted(eventId, type, merchantOrderId, amount);
    }
}
