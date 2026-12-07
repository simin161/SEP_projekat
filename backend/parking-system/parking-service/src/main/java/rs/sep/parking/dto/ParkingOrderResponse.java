package rs.sep.parking.dto;

import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ParkingOrderResponse(UUID id,
                                   OrderType type,
                                   OrderStatus status,
                                   UUID zoneId,
                                   String zoneName,
                                   UUID vehicleId,
                                   String plateNumber,
                                   int durationMinutes,
                                   BigDecimal amount,
                                   String currency,
                                   Instant expiresAt,
                                   UUID sessionId,
                                   String globalTransactionId,
                                   Instant createdAt) {

    public static ParkingOrderResponse from(ParkingOrder order) {
        return new ParkingOrderResponse(order.getId(), order.getType(), order.getStatus(), order.getZone().getId(),
                order.getZone().getName(), order.getVehicle().getId(), order.getVehicle().getPlateNumber(),
                order.getDurationMin(), order.getAmount(), order.getCurrency(), order.getExpiresAt(),
                order.getSession() == null ? null : order.getSession().getId(), order.getGlobalTransactionId(),
                order.getCreatedAt());
    }
}
