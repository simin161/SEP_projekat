package rs.sep.parking.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.parking.common.components.WebhookAuthenticator;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.dto.psp.PspWebhookPayload;
import rs.sep.parking.exceptions.InvalidWebhookPayloadException;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.service.WebhookService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;


@Slf4j
@RestController
public class WebhookController {

    private final WebhookAuthenticator webhookAuthenticator;
    private final WebhookService webhookService;
    private final JsonMapper jsonMapper;

    public WebhookController(WebhookAuthenticator webhookAuthenticator, WebhookService webhookService,
                             JsonMapper jsonMapper) {
        this.webhookAuthenticator = webhookAuthenticator;
        this.webhookService = webhookService;
        this.jsonMapper = jsonMapper;
    }

    @PostMapping(value = WebhookAuthenticator.PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> receive(@RequestBody byte[] body,
                                        @RequestHeader(name = "X-Timestamp", required = false) String timestamp,
                                        @RequestHeader(name = "X-Nonce", required = false) String nonce,
                                        @RequestHeader(name = "X-Signature", required = false) String signature) {
        webhookAuthenticator.verify(timestamp, nonce, signature, body);

        PspWebhookPayload payload = parse(body);
        Optional<PspEvent> event = toEvent(payload);
        if (event.isEmpty()) {
            log.info("Webhook {} of type {} acknowledged without action", payload.eventId(), payload.type());
            return ResponseEntity.ok().build();
        }

        webhookService.handle(event.get());
        return ResponseEntity.ok().build();
    }

    private PspWebhookPayload parse(byte[] body) {
        try {
            return jsonMapper.readValue(body, PspWebhookPayload.class);
        } catch (JacksonException e) {
            throw new InvalidWebhookPayloadException("Body is not a valid webhook event", e);
        }
    }

    private static Optional<PspEvent> toEvent(PspWebhookPayload payload) {
        if (isBlank(payload.eventId()) || isBlank(payload.type())
                || isBlank(payload.paymentId()) || isBlank(payload.merchantOrderId())) {
            throw new InvalidWebhookPayloadException("eventId, type, paymentId and merchantOrderId are required");
        }
        Optional<PspEventType> type = PspEventType.fromWire(payload.type());
        if (type.isEmpty()) {
            if (PspEventType.IGNORED.contains(payload.type())) {
                return Optional.empty();
            }
            throw new InvalidWebhookPayloadException("Unknown event type " + payload.type());
        }
        return Optional.of(new PspEvent(payload.eventId(), type.get(), payload.paymentId(), payload.merchantOrderId(),
                payload.amount(), payload.currency(), payload.globalTransactionId(), payload.occurredAt()));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
