package rs.sep.psp.webhook;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.psp.repository.WebhookDeliveryRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookDispatcher {

    static final int MAX_IN_FLIGHT = 10;
    static final Duration LEASE = Duration.ofSeconds(30);

    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookSender webhookSender;
    private final Clock clock;

    private final Map<UUID, Semaphore> slotsByMerchant = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Scheduled(fixedDelayString = "${sep.webhook.poll-interval:500ms}")
    public void dispatch() {
        Instant now = clock.instant();
        for (UUID merchantId : deliveryRepository.findMerchantsWithDue(now)) {
            Semaphore slots = slotsByMerchant.computeIfAbsent(merchantId, id -> new Semaphore(MAX_IN_FLIGHT));
            int free = slots.availablePermits();
            if (free == 0) {
                continue;
            }
            for (UUID deliveryId : deliveryRepository.claimDue(merchantId, now, now.plus(LEASE), free)) {
                slots.acquireUninterruptibly();
                executor.execute(() -> sendAndRelease(deliveryId, slots));
            }
        }
    }

    private void sendAndRelease(UUID deliveryId, Semaphore slots) {
        try {
            webhookSender.send(deliveryId);
        } catch (RuntimeException e) {
            log.error("Webhook {} could not be processed", deliveryId, e);
        } finally {
            slots.release();
        }
    }

    @PreDestroy
    void stop() {
        executor.close();
    }
}
