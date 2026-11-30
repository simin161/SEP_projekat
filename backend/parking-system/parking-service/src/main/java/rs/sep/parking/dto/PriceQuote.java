package rs.sep.parking.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PriceQuote(UUID zoneId,
                         int durationMinutes,
                         BigDecimal amount,
                         String currency,
                         Instant startAt,
                         Instant endAt) {
}
