package rs.sep.parking.common.components;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.model.Tariff;
import rs.sep.parking.model.TimeWindow;
import rs.sep.parking.model.Zone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class PriceCalculator {
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    private final ParkingProperties properties;

    public BigDecimal price(Zone zone, Instant start, int durationMinutes){
        Map<Tariff, Integer> minutesPerTariff = new LinkedHashMap<>();
        for (int m = 0; m < durationMinutes; m++) {
            LocalTime time = start.plus(m, ChronoUnit.MINUTES).atZone(properties.timeZone()).toLocalTime();
            tariffAt(zone, time).ifPresent(t -> minutesPerTariff.merge(t, 1, Integer::sum));
        }

        BigDecimal total = BigDecimal.ZERO;
        for (var entry : minutesPerTariff.entrySet()) {
            total = total.add(entry.getKey().getPricePerHour().multiply(BigDecimal.valueOf(entry.getValue())));
        }

        return total.divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
    }

    private static Optional<Tariff> tariffAt(Zone zone, LocalTime time) {
        return zone.getTariffs().stream()
                .filter(t -> new TimeWindow(t.getTimeFrom(), t.getTimeTo()).covers(time))
                .findFirst();
    }
}
