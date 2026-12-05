package rs.sep.parking.dto;

import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.SessionStatus;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ParkingSessionResponse(UUID id,
                                     UUID zoneId,
                                     String zoneName,
                                     String plateNumber,
                                     Instant startAt,
                                     Instant endAt,
                                     SessionStatus displayStatus,
                                     long remainingSeconds,
                                     int extensionsCount,
                                     List<PaymentLine> payments) {

    public static ParkingSessionResponse from(ParkingSession session, List<PaymentLine> payments, Instant now) {
        return new ParkingSessionResponse(session.getId(), session.getZone().getId(), session.getZone().getName(),
                session.getVehicle().getPlateNumber(), session.getStartAt(), session.getEndAt(),
                displayStatus(session, now), remainingSeconds(session, now), session.getExtensionsCount(), payments);
    }

    private static SessionStatus displayStatus(ParkingSession session, Instant now) {
        if (session.getStatus() == SessionStatus.ACTIVE && !session.getEndAt().isAfter(now)) {
            return SessionStatus.EXPIRED;
        }
        return session.getStatus();
    }

    private static long remainingSeconds(ParkingSession session, Instant now) {
        return Math.max(0, Duration.between(now, session.getEndAt()).getSeconds());
    }

    public record PaymentLine(UUID orderId,
                              OrderType type,
                              BigDecimal amount,
                              String currency,
                              String globalTransactionId,
                              OrderStatus status,
                              Instant paidAt) {

        public static PaymentLine from(ParkingOrder order) {
            return new PaymentLine(order.getId(), order.getType(), order.getAmount(), order.getCurrency(),
                    order.getGlobalTransactionId(), order.getStatus(),
                    order.getStatus() == OrderStatus.COMPLETED ? order.getUpdatedAt() : null);
        }
    }
}
