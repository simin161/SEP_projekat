package rs.sep.psp.webhook;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import rs.sep.psp.client.WebhookClient;
import rs.sep.psp.model.WebhookDelivery;
import rs.sep.psp.model.enums.WebhookDeliveryStatus;
import rs.sep.psp.repository.WebhookDeliveryRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookSender {

    static final int MAX_ATTEMPTS = 12;
    static final Duration FIRST_DELAY = Duration.ofSeconds(5);
    static final Duration MAX_DELAY = Duration.ofMinutes(5);

    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookClient webhookClient;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public void send(UUID deliveryId) {
        WebhookDelivery delivery = deliveryRepository.findWithEventAndMerchant(deliveryId).orElseThrow();
        String eventId = delivery.getEvent().getEventId().toString();

        delivery.setAttempts(delivery.getAttempts() + 1);
        try {
            String body = jsonMapper.writeValueAsString(delivery.getEvent().getPayload());
            webhookClient.deliver(delivery.getMerchant(), eventId, body);
            delivered(delivery);
        } catch (RuntimeException e) {
            failed(delivery, e);
        }
        deliveryRepository.save(delivery);
    }

    private void delivered(WebhookDelivery delivery) {
        delivery.setStatus(WebhookDeliveryStatus.DELIVERED);
        delivery.setDeliveredAt(clock.instant());
        delivery.setLastError(null);
        log.info("Webhook {} delivered, attempt {}", delivery.getId(), delivery.getAttempts());
    }

    private void failed(WebhookDelivery delivery, RuntimeException e) {
        delivery.setLastError(e.getClass().getSimpleName());
        if (delivery.getAttempts() >= MAX_ATTEMPTS) {
            delivery.setStatus(WebhookDeliveryStatus.FAILED);
            log.error("Webhook {} given up after {} attempts", delivery.getId(), delivery.getAttempts(), e);
            return;
        }
        delivery.setNextAttemptAt(clock.instant().plus(delayAfter(delivery.getAttempts())));
        log.warn("Webhook {} failed, attempt {}: {}", delivery.getId(), delivery.getAttempts(), e.getMessage());
    }

    private Duration delayAfter(int attempts) {
        Duration delay = FIRST_DELAY.multipliedBy(1L << (attempts - 1));
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
