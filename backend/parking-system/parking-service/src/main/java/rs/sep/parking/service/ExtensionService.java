package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.components.ZoneRuleValidator;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.ExtensionOptions;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.ZoneRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Extending an active session. An extension is a new purchase with its own order and payment; the session
 * itself changes only once that payment is confirmed.
 */
@Service
@RequiredArgsConstructor
public class ExtensionService {

    static final String ALREADY_PENDING = "An extension of this session is already waiting for payment.";

    private final ParkingSessionRepository sessions;
    private final ExtensionRepository extensions;
    private final ParkingOrderRepository orders;
    private final ZoneRepository zones;
    private final ZoneService zoneService;
    private final ZoneRuleValidator zoneRuleValidator;
    private final StatusHistoryService statusHistoryService;
    private final ParkingProperties parkingProperties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ExtensionOptions options(UUID userId, UUID sessionId) {
        ParkingSession session = ownSession(userId, sessionId);
        Zone zone = zones.findWithDetailsById(session.getZone().getId())
                .orElseThrow(() -> new NotFoundException("Zone"));

        Optional<Extension> pending = extensions.findBySessionIdAndStatus(sessionId, ExtensionStatus.PENDING);
        if (pending.isPresent()) {
            return new ExtensionOptions(zone.getRule().getParkingStepMinutes(), 0,
                    ParkingOrderResponse.from(pending.get().getOrder()));
        }
        int maxMinutes = zoneRuleValidator.maxExtensionMinutes(session, zone, clock.instant());
        return new ExtensionOptions(zone.getRule().getParkingStepMinutes(), maxMinutes, null);
    }

    @Transactional(readOnly = true)
    public PriceQuote quote(UUID userId, UUID sessionId, int durationMinutes) {
        return zoneService.quoteExtension(ownSession(userId, sessionId), durationMinutes, clock.instant());
    }

    /** Creates the order and the extension together; the driver then pays the order like any other. */
    @Transactional
    public ParkingOrderResponse start(UUID userId, UUID sessionId, int durationMinutes) {
        // The lock makes parallel requests for one session wait, so the second one sees the first one's extension.
        ParkingSession session = sessions.findByIdAndUserIdForUpdate(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Session"));
        if (extensions.findBySessionIdAndStatus(sessionId, ExtensionStatus.PENDING).isPresent()) {
            throw new DuplicateFoundException(ALREADY_PENDING);
        }

        // Read after the lock: a request that waited must be judged by the time it got its turn.
        Instant now = clock.instant();
        PriceQuote quote = zoneService.quoteExtension(session, durationMinutes, now);

        ParkingOrder order = orders.save(ParkingOrder.builder()
                .userId(userId)
                .vehicle(session.getVehicle())
                .zone(session.getZone())
                .session(session)
                .type(OrderType.EXTENSION)
                .durationMin(quote.durationMinutes())
                .amount(quote.amount())
                .currency(quote.currency())
                .merchantOrderId(UUID.randomUUID().toString())
                .expiresAt(payableUntil(session, now))
                .build());
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), null,
                order.getStatus(), StatusReasons.CREATED);

        Extension extension = extensions.save(Extension.builder()
                .session(session)
                .order(order)
                .durationMin(quote.durationMinutes())
                .previousEndAt(session.getEndAt())
                .initiatedAt(now)
                .build());
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.EXTENSION, extension.getId(), null,
                extension.getStatus(), StatusReasons.CREATED);

        return ParkingOrderResponse.from(order);
    }

    /** After the grace period a payment would only be refunded, so it must not even be started then. */
    private Instant payableUntil(ParkingSession session, Instant now) {
        Instant usual = now.plus(parkingProperties.orderPaymentTimeout());
        Instant graceEnd = session.getEndAt().plus(parkingProperties.extensionGrace());
        return usual.isBefore(graceEnd) ? usual : graceEnd;
    }

    private ParkingSession ownSession(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).orElseThrow(() -> new NotFoundException("Session"));
    }
}
