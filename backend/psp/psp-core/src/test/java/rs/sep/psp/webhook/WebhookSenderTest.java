package rs.sep.psp.webhook;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.psp.client.WebhookClient;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.model.WebhookDelivery;
import rs.sep.psp.model.enums.WebhookDeliveryStatus;
import rs.sep.psp.repository.WebhookDeliveryRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class WebhookSenderTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final UUID DELIVERY_ID = UUID.randomUUID();
    private static final UUID EVENT_ID = UUID.randomUUID();

    private final WebhookDeliveryRepository deliveryRepository = mock(WebhookDeliveryRepository.class);
    private final WebhookClient webhookClient = mock(WebhookClient.class);
    private final WebhookSender sender = new WebhookSender(deliveryRepository, webhookClient,
            JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC));

    private final Merchant merchant = Merchant.builder().merchantId("parking-local").build();
    private WebhookDelivery delivery;

    @BeforeEach
    void setUp() {
        OutboxEvent event = OutboxEvent.builder().eventId(EVENT_ID).payload(Map.of("amount", "200.00")).build();
        delivery = WebhookDelivery.builder().event(event).merchant(merchant).nextAttemptAt(NOW).build();
        given(deliveryRepository.findWithEventAndMerchant(DELIVERY_ID)).willReturn(Optional.of(delivery));
    }

    private void merchantIsDown() {
        willThrow(new ResourceAccessException("timeout")).given(webhookClient).deliver(any(), any(), any());
    }

    @Test
    void deliveredIsMarked() {
        sender.send(DELIVERY_ID);

        verify(webhookClient).deliver(merchant, EVENT_ID.toString(), "{\"amount\":\"200.00\"}");
        verify(deliveryRepository).save(delivery);
        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryStatus.DELIVERED);
        assertThat(delivery.getDeliveredAt()).isEqualTo(NOW);
        assertThat(delivery.getAttempts()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"1, 5", "2, 10", "3, 20", "6, 160", "7, 300", "8, 300", "11, 300"})
    void failureSchedulesBackoff(int attempt, long seconds) {
        delivery.setAttempts(attempt - 1);
        merchantIsDown();

        sender.send(DELIVERY_ID);

        verify(deliveryRepository).save(delivery);
        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(delivery.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(seconds));
        assertThat(delivery.getLastError()).isEqualTo("ResourceAccessException");
    }

    @Test
    void retryKeepsEventId() {
        merchantIsDown();

        sender.send(DELIVERY_ID);
        sender.send(DELIVERY_ID);

        verify(webhookClient, times(2)).deliver(merchant, EVENT_ID.toString(), "{\"amount\":\"200.00\"}");
        assertThat(delivery.getAttempts()).isEqualTo(2);
    }

    @Test
    void twelfthFailureGivesUp() {
        delivery.setAttempts(11);
        merchantIsDown();

        sender.send(DELIVERY_ID);

        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        assertThat(delivery.getAttempts()).isEqualTo(12);
    }
}
