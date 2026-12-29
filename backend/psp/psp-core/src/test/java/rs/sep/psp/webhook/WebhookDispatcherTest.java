package rs.sep.psp.webhook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import rs.sep.psp.repository.WebhookDeliveryRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class WebhookDispatcherTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final Instant LEASE_END = NOW.plusSeconds(30);
    private static final UUID SLOW = UUID.randomUUID();
    private static final UUID FAST = UUID.randomUUID();

    private final WebhookDeliveryRepository deliveryRepository = mock(WebhookDeliveryRepository.class);
    private final WebhookSender sender = mock(WebhookSender.class);
    private final WebhookDispatcher dispatcher = new WebhookDispatcher(deliveryRepository, sender,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final CountDownLatch slowMerchantAnswers = new CountDownLatch(1);

    @AfterEach
    void tearDown() {
        slowMerchantAnswers.countDown();
        dispatcher.stop();
    }

    private void slowMerchantHasTenDeliveries() {
        List<UUID> ids = IntStream.range(0, 10).mapToObj(i -> UUID.randomUUID()).toList();
        given(deliveryRepository.claimDue(SLOW, NOW, LEASE_END, 10)).willReturn(ids);
        for (UUID id : ids) {
            willAnswer(invocation -> {
                slowMerchantAnswers.await();
                return null;
            }).given(sender).send(id);
        }
    }

    @Test
    void slowMerchantDoesNotDelayOthers() {
        UUID fastDelivery = UUID.randomUUID();
        slowMerchantHasTenDeliveries();
        given(deliveryRepository.findMerchantsWithDue(NOW)).willReturn(List.of(SLOW, FAST));
        given(deliveryRepository.claimDue(FAST, NOW, LEASE_END, 10)).willReturn(List.of(fastDelivery));

        dispatcher.dispatch();

        verify(sender, timeout(2000)).send(fastDelivery);
    }

    @Test
    void merchantNeverHasMoreThanTenInFlight() {
        slowMerchantHasTenDeliveries();
        given(deliveryRepository.findMerchantsWithDue(NOW)).willReturn(List.of(SLOW));

        dispatcher.dispatch();
        dispatcher.dispatch();

        verify(deliveryRepository, times(1)).claimDue(eq(SLOW), any(), any(), anyInt());
    }

    @Test
    void slotIsFreedAfterFailure() {
        UUID broken = UUID.randomUUID();
        given(deliveryRepository.findMerchantsWithDue(NOW)).willReturn(List.of(FAST));
        given(deliveryRepository.claimDue(FAST, NOW, LEASE_END, 10)).willReturn(List.of(broken), List.of());
        willThrow(new IllegalStateException("database is down")).given(sender).send(broken);

        dispatcher.dispatch();
        dispatcher.stop();
        dispatcher.dispatch();

        verify(deliveryRepository, times(2)).claimDue(FAST, NOW, LEASE_END, 10);
    }
}
