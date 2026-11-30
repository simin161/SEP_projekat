package rs.sep.parking.dto;

import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ParkingOrderResponse(UUID id,
                                   OrderStatus status,
                                   UUID zoneId,
                                   String zoneName,
                                   UUID vehicleId,
                                   String plateNumber,
                                   int durationMinutes,
                                   BigDecimal amount,
                                   String currency,
                                   Instant expiresAt,
                                   Instant createdAt) {

    public static ParkingOrderResponse from(ParkingOrder order) {
        return new ParkingOrderResponse(order.getId(), order.getStatus(), order.getZone().getId(),
                order.getZone().getName(), order.getVehicle().getId(), order.getVehicle().getPlateNumber(),
                order.getDurationMin(), order.getAmount(), order.getCurrency(), order.getExpiresAt(), order.getCreatedAt());
    }
}
