package rs.sep.parking.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.handlers.OrderPaymentHandler;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.WebhookInboxRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class WebhookService {

    private final WebhookInboxRepository webhookInboxRepository;
    private final ParkingOrderRepository parkingOrderRepository;
    private final Map<OrderType, OrderPaymentHandler> handlers;
    private final Clock clock;

    public WebhookService(WebhookInboxRepository webhookInboxRepository,
                          ParkingOrderRepository parkingOrderRepository,
                          List<OrderPaymentHandler> handlers,
                          Clock clock) {
        this.webhookInboxRepository = webhookInboxRepository;
        this.parkingOrderRepository = parkingOrderRepository;
        this.handlers = handlers.stream().collect(Collectors.toMap(OrderPaymentHandler::type, Function.identity()));
        this.clock = clock;
    }

    @Transactional
    public void handle(PspEvent event) {
        Instant now = clock.instant();
        if (webhookInboxRepository.insertIfAbsent(event.eventId(), event.type().wire(), event.paymentId(), now) == 0) {
            log.info("Webhook {} already received, ignoring duplicate", event.eventId());
            return;
        }

        Optional<ParkingOrder> found = parkingOrderRepository.findLockedByMerchantOrderId(event.merchantOrderId());
        if (found.isEmpty()) {
            log.warn("Webhook {} ({}) refers to unknown order {}", event.eventId(), event.type().wire(),
                    event.merchantOrderId());
            webhookInboxRepository.markProcessed(event.eventId(), now);
            return;
        }

        ParkingOrder order = found.get();
        OrderPaymentHandler handler = handlers.get(order.getType());
        if (handler == null) {
            throw new IllegalStateException("No payment handler for " + order.getType() + " orders");
        }

        switch (event.type()) {
            case PAYMENT_SUCCEEDED -> handler.onSucceeded(order, event);
            case PAYMENT_FAILED -> handler.onFailed(order, event);
            case PAYMENT_EXPIRED -> handler.onExpired(order, event);
        }
        webhookInboxRepository.markProcessed(event.eventId(), now);
        log.info("Webhook {} ({}) applied to order {}", event.eventId(), event.type().wire(), order.getId());
    }
}
