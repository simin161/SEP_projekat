package rs.sep.psp.webhook;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.OutboxEvent;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.WebhookDelivery;
import rs.sep.psp.model.enums.WebhookDeliveryStatus;
import rs.sep.psp.repository.WebhookDeliveryRepository;
import rs.sep.psp.service.OutboxService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class WebhookOutboxTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final UUID PAYMENT_ID = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000002");

    private final OutboxService outboxService = mock(OutboxService.class);
    private final WebhookDeliveryRepository deliveryRepository = mock(WebhookDeliveryRepository.class);
    private final WebhookOutbox webhookOutbox = new WebhookOutbox(outboxService, deliveryRepository,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void storesEventAndDueDeliveryForTheMerchant() {
        Merchant merchant = Merchant.builder().merchantId("parking-local").build();
        Payment payment = Payment.builder().merchant(merchant).merchantOrderId("ORDER-7")
                .amount(new BigDecimal("200.00")).currency("RSD").globalTransactionId("GTX-1").build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        OutboxEvent event = OutboxEvent.builder().eventId(UUID.randomUUID()).build();
        given(outboxService.enqueue(any(), any(), any(), any())).willReturn(event);

        webhookOutbox.enqueue(payment, "payment.succeeded");

        verify(outboxService).enqueue(eq("payment.succeeded"), isNull(), isNull(), eq(Map.of(
                "paymentId", PAYMENT_ID.toString(), "merchantOrderId", "ORDER-7", "amount", "200.00",
                "currency", "RSD", "globalTransactionId", "GTX-1", "occurredAt", "2026-12-30T10:00:00Z")));
        ArgumentCaptor<WebhookDelivery> saved = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveryRepository).save(saved.capture());
        assertThat(saved.getValue().getEvent()).isSameAs(event);
        assertThat(saved.getValue().getMerchant()).isSameAs(merchant);
        assertThat(saved.getValue().getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(saved.getValue().getNextAttemptAt()).isEqualTo(NOW);
    }

    @Test
    void expiredPaymentHasNoGlobalTransactionId() {
        Payment payment = Payment.builder().merchant(new Merchant()).merchantOrderId("ORDER-8")
                .amount(new BigDecimal("200.00")).currency("RSD").build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);

        webhookOutbox.enqueue(payment, "payment.expired");

        Map<String, Object> expected = new HashMap<>(Map.of(
                "paymentId", PAYMENT_ID.toString(), "merchantOrderId", "ORDER-8", "amount", "200.00",
                "currency", "RSD", "occurredAt", "2026-12-30T10:00:00Z"));
        expected.put("globalTransactionId", null);
        verify(outboxService).enqueue(eq("payment.expired"), isNull(), isNull(), eq(expected));
    }
}
