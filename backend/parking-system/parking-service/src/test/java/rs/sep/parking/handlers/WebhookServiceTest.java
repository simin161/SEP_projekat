package rs.sep.parking.handlers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.WebhookInboxRepository;
import rs.sep.parking.service.WebhookService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class WebhookServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:35:00Z");

    @Mock
    WebhookInboxRepository webhookInboxRepository;

    @Mock
    ParkingOrderRepository parkingOrderRepository;

    private final RecordingHandler initialHandler = new RecordingHandler(OrderType.INITIAL);

    private WebhookService service(OrderPaymentHandler... handlers) {
        return new WebhookService(webhookInboxRepository, parkingOrderRepository, List.of(handlers),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void firstDeliveryIsClaimedDispatchedAndMarkedProcessed() {
        ParkingOrder order = givenFirstDeliveryFor(OrderType.INITIAL);
        PspEvent event = event("evt-1", PspEventType.PAYMENT_SUCCEEDED);

        service(initialHandler).handle(event);

        verify(webhookInboxRepository).insertIfAbsent("evt-1", "payment.succeeded", "p-1", NOW);
        assertThat(initialHandler.calls).containsExactly("succeeded:evt-1");
        assertThat(initialHandler.orders).containsExactly(order);
        verify(webhookInboxRepository).markProcessed("evt-1", NOW);
    }

    @Test
    void duplicateEventIsNotProcessedAgain() {
        given(webhookInboxRepository.insertIfAbsent(anyString(), anyString(), anyString(), any())).willReturn(0);

        service(initialHandler).handle(event("evt-1", PspEventType.PAYMENT_SUCCEEDED));

        verifyNoInteractions(parkingOrderRepository);
        assertThat(initialHandler.calls).isEmpty();
        verify(webhookInboxRepository, never()).markProcessed(anyString(), any());
    }

    @Test
    void failedPaymentGoesToOnFailed() {
        givenFirstDeliveryFor(OrderType.INITIAL);

        service(initialHandler).handle(event("evt-2", PspEventType.PAYMENT_FAILED));

        assertThat(initialHandler.calls).containsExactly("failed:evt-2");
    }

    @Test
    void expiredPaymentGoesToOnExpired() {
        givenFirstDeliveryFor(OrderType.INITIAL);

        service(initialHandler).handle(event("evt-3", PspEventType.PAYMENT_EXPIRED));

        assertThat(initialHandler.calls).containsExactly("expired:evt-3");
    }

    @Test
    void eventsAreRoutedByOrderType() {
        RecordingHandler extensionHandler = new RecordingHandler(OrderType.EXTENSION);
        givenFirstDeliveryFor(OrderType.EXTENSION);

        service(initialHandler, extensionHandler).handle(event("evt-4", PspEventType.PAYMENT_SUCCEEDED));

        assertThat(extensionHandler.calls).containsExactly("succeeded:evt-4");
        assertThat(initialHandler.calls).isEmpty();
    }

    @Test
    void unknownOrderIsAcknowledgedWithoutAction() {
        given(webhookInboxRepository.insertIfAbsent(anyString(), anyString(), anyString(), any())).willReturn(1);
        given(parkingOrderRepository.findLockedByMerchantOrderId("o-1")).willReturn(Optional.empty());

        assertThatNoException().isThrownBy(() -> service(initialHandler).handle(event("evt-1", PspEventType.PAYMENT_SUCCEEDED)));

        assertThat(initialHandler.calls).isEmpty();
        verify(webhookInboxRepository).markProcessed("evt-1", NOW);
    }

    @Test
    void orderTypeWithoutHandlerFailsSoThePspRetries() {
        givenFirstDeliveryFor(OrderType.EXTENSION);

        assertThatThrownBy(() -> service(initialHandler).handle(event("evt-1", PspEventType.PAYMENT_SUCCEEDED)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No payment handler for EXTENSION orders");

        verify(webhookInboxRepository, never()).markProcessed(anyString(), any());
    }

    @Test
    void handlerFailureIsNotMarkedProcessed() {
        givenFirstDeliveryFor(OrderType.INITIAL);
        OrderPaymentHandler failing = new RecordingHandler(OrderType.INITIAL) {
            @Override
            public void onSucceeded(ParkingOrder order, PspEvent event) {
                throw new IllegalStateException("database down");
            }
        };

        assertThatThrownBy(() -> service(failing).handle(event("evt-1", PspEventType.PAYMENT_SUCCEEDED)))
                .hasMessage("database down");

        verify(webhookInboxRepository, never()).markProcessed(anyString(), any());
    }

    @Test
    void startsWithoutAnyHandler() {
        assertThatNoException().isThrownBy(this::service);
    }

    @Test
    void twoHandlersForTheSameTypeFailAtStartup() {
        assertThatThrownBy(() -> service(initialHandler, new RecordingHandler(OrderType.INITIAL)))
                .isInstanceOf(IllegalStateException.class);
    }

    // --- helpers ---

    private ParkingOrder givenFirstDeliveryFor(OrderType type) {
        ParkingOrder order = ParkingOrder.builder()
                .type(type)
                .merchantOrderId("o-1")
                .amount(new BigDecimal("100.00"))
                .currency("RSD")
                .build();
        given(webhookInboxRepository.insertIfAbsent(anyString(), anyString(), anyString(), any())).willReturn(1);
        given(parkingOrderRepository.findLockedByMerchantOrderId("o-1")).willReturn(Optional.of(order));
        return order;
    }

    private static PspEvent event(String eventId, PspEventType type) {
        return new PspEvent(eventId, type, "p-1", "o-1", new BigDecimal("100.00"), "RSD", "gtx-1", NOW);
    }

    private static class RecordingHandler implements OrderPaymentHandler {

        private final OrderType type;
        final List<String> calls = new ArrayList<>();
        final List<ParkingOrder> orders = new ArrayList<>();

        RecordingHandler(OrderType type) {
            this.type = type;
        }

        @Override
        public OrderType type() {
            return type;
        }

        @Override
        public void onSucceeded(ParkingOrder order, PspEvent event) {
            record("succeeded", order, event);
        }

        @Override
        public void onFailed(ParkingOrder order, PspEvent event) {
            record("failed", order, event);
        }

        @Override
        public void onExpired(ParkingOrder order, PspEvent event) {
            record("expired", order, event);
        }

        private void record(String kind, ParkingOrder order, PspEvent event) {
            calls.add(kind + ":" + event.eventId());
            orders.add(order);
        }
    }
}
