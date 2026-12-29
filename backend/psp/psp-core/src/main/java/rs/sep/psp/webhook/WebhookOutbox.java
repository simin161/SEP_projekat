package rs.sep.psp.webhook;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.WebhookDelivery;
import rs.sep.psp.repository.WebhookDeliveryRepository;
import rs.sep.psp.service.OutboxService;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class WebhookOutbox {

    public static final String PAYMENT_SUCCEEDED = "payment.succeeded";
    public static final String PAYMENT_EXPIRED = "payment.expired";

    private final OutboxService outboxService;
    private final WebhookDeliveryRepository deliveryRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Payment payment, String type) {
        Instant now = clock.instant();

        Map<String, Object> data = new HashMap<>();
        data.put("paymentId", payment.getId().toString());
        data.put("merchantOrderId", payment.getMerchantOrderId());
        data.put("amount", payment.getAmount().toPlainString());
        data.put("currency", payment.getCurrency());
        data.put("globalTransactionId", payment.getGlobalTransactionId());
        data.put("occurredAt", now.toString());

        OutboxEvent event = outboxService.enqueue(type, null, null, data);
        deliveryRepository.save(WebhookDelivery.builder()
                .event(event)
                .merchant(payment.getMerchant())
                .nextAttemptAt(now)
                .build());
    }
}
