package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.ParkingOrderRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.repositories.ZoneRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ParkingOrderService {

    private final ParkingOrderRepository parkingOrderRepository;
    private final ParkingSessionRepository parkingSessionRepository;
    private final VehicleRepository vehicleRepository;
    private final ZoneRepository zoneRepository;
    private final ZoneService zoneService;
    private final ParkingProperties parkingProperties;
    private final Clock clock;
    private final StatusHistoryService statusHistoryService;

    @Transactional
    public ParkingOrderResponse create(ParkingOrderRequest request, UUID userId) {
        Vehicle vehicle = vehicleRepository.findByIdAndUserId(request.vehicleId(), userId)
                .orElseThrow(() -> new NotFoundException("Vehicle"));

        Instant now = clock.instant();
        if (parkingSessionRepository.existsActiveForVehicle(vehicle.getId(), now)) {
            throw new DuplicateFoundException("Vehicle " + vehicle.getPlateNumber() + " already has an active parking session.");
        }

        PriceQuote quote = zoneService.quote(request.zoneId(), request.durationMinutes(), now);

        ParkingOrder order = parkingOrderRepository.save(ParkingOrder.builder()
                .userId(userId)
                .vehicle(vehicle)
                .zone(zoneRepository.getReferenceById(request.zoneId()))
                .type(OrderType.INITIAL)
                .durationMin(quote.durationMinutes())
                .amount(quote.amount())
                .currency(quote.currency())
                .merchantOrderId(UUID.randomUUID().toString())
                .expiresAt(now.plus(parkingProperties.orderPaymentTimeout()))
                .build());
        statusHistoryService.recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), null, order.getStatus(), StatusReasons.CREATED);
        return ParkingOrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public Page<ParkingOrderResponse> list(UUID userId, Pageable pageable) {
        return parkingOrderRepository.findAllByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(ParkingOrderResponse::from);
    }

    @Transactional(readOnly = true)
    public ParkingOrderResponse getByPayment(UUID userId, String paymentId) {
        return parkingOrderRepository.findByPspPaymentIdAndUserId(paymentId, userId)
                .map(ParkingOrderResponse::from)
                .orElseThrow(() -> new NotFoundException("Order"));
    }
}
