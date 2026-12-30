package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.model.Tariff;
import rs.sep.parking.model.Zone;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Plain unit tests, no Spring. Times are written as Belgrade wall-clock times; expected prices are
 * exact (isEqualTo on BigDecimal also checks the scale, so "90.00" asserts two decimals).
 */
public class PriceCalculatorTest {
    private final PriceCalculator calculator = new PriceCalculator(new ParkingProperties(ZoneId.of("Europe/Belgrade"), Duration.ofMinutes(15), Duration.ofMinutes(4)));

    // --- one tariff ---

    @Test
    void fullyInsideOneTariff() {
        Zone z1 = zone(tariff(7, 21, "120.00"));

        assertThat(calculator.price(z1, belgrade(2026, 11, 24, 10, 0), 45)).isEqualTo(price("90.00"));
    }

    @Test
    void stopsWhereTariffEnds() {
        // 20:30–21:00 paid, 21:00–21:30 free
        Zone zone = zone(tariff(7, 21, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 20, 30), 60)).isEqualTo(price("50.00"));
    }

    @Test
    void startsWhereTariffStarts() {
        // 06:30–07:00 free, 07:00–07:30 paid
        Zone zone = zone(tariff(7, 21, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 6, 30), 60)).isEqualTo(price("50.00"));
    }

    @Test
    void wholePeriodWithoutTariffIsFree() {
        Zone zone = zone(tariff(7, 21, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 21, 30), 60)).isEqualTo(price("0.00"));
    }

    @Test
    void gapBetweenTariffsIsFree() {
        // Only 11:30–12:00 is covered by a tariff; 12:00–13:30 is free.
        Zone zone = zone(tariff(7, 12, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 11, 30), 120)).isEqualTo(price("50.00"));
    }

    // --- several tariffs ---

    @Test
    void tariffChangeAtMidnightBoundary() {
        // G1: 21:30–22:00 @ 100.00 = 50.00, 22:00–22:30 @ 40.00 = 20.00
        Zone g1 = zone(tariff(7, 22, "100.00"), tariff(22, 7, "40.00"));

        assertThat(calculator.price(g1, belgrade(2026, 11, 24, 21, 30), 60)).isEqualTo(price("70.00"));
    }

    @Test
    void overnightTariffContinuesAfterMidnight() {
        // 23:00–07:00 is all night rate: 8 h × 40.00
        Zone g1 = zone(tariff(7, 22, "100.00"), tariff(22, 7, "40.00"));

        assertThat(calculator.price(g1, belgrade(2026, 11, 24, 23, 0), 8 * 60)).isEqualTo(price("320.00"));
    }

    @Test
    void fullDayAcrossBothTariffs() {
        // 10:00 → 10:00 next day: 12 h + 3 h @ 100.00 = 1500.00, 9 h @ 40.00 = 360.00
        Zone g1 = zone(tariff(7, 22, "100.00"), tariff(22, 7, "40.00"));

        assertThat(calculator.price(g1, belgrade(2026, 11, 24, 10, 0), 24 * 60)).isEqualTo(price("1860.00"));
    }

    @Test
    void firstMatchingTariffWinsWhenTariffsOverlap() {
        // Overlapping tariffs are bad data; the first one in the zone's list (ordered by timeFrom) is used.
        Zone zone = zone(tariff(0, 0, "10.00"), tariff(7, 21, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 10, 0), 60)).isEqualTo(price("10.00"));
    }

    // --- rounding and amounts ---

    @Test
    void roundsOnlyAtTheEnd() {
        // 100.00 × 45 / 60 = 75.00 exactly; rounding each minute to 0.01 would give 1.67 × 45 = 75.15.
        Zone zone = zone(tariff(0, 0, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 10, 0), 45)).isEqualTo(price("75.00"));
    }

    @Test
    void roundsHalfUp() {
        // 0.30 × 1 / 60 = 0.005 → 0.01 (HALF_EVEN would give 0.00)
        Zone zone = zone(tariff(0, 0, "0.30"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 10, 0), 1)).isEqualTo(price("0.01"));
    }

    @Test
    void fractionalCentsRoundToNearest() {
        // 1.00 × 1 / 60 = 0.0166… → 0.02
        Zone zone = zone(tariff(0, 0, "1.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 10, 0), 1)).isEqualTo(price("0.02"));
    }

    @Test
    void smallHourlyPriceLikeAirportInEuro() {
        // A1: 2.50 × 90 / 60 = 3.75
        Zone a1 = zone(tariff(0, 0, "2.50"));

        assertThat(calculator.price(a1, belgrade(2026, 11, 24, 10, 0), 90)).isEqualTo(price("3.75"));
    }

    @Test
    void zeroDurationCostsNothing() {
        Zone zone = zone(tariff(0, 0, "100.00"));

        assertThat(calculator.price(zone, belgrade(2026, 11, 24, 10, 0), 0)).isEqualTo(price("0.00"));
    }

    @Test
    void zoneWithoutTariffsIsFree() {
        assertThat(calculator.price(zone(), belgrade(2026, 11, 24, 10, 0), 60)).isEqualTo(price("0.00"));
    }

    // --- time zone and daylight saving time ---

    @Test
    void tariffHoursAreBelgradeTimeNotUtc() {
        // 06:30 UTC is 07:30 in Belgrade (winter, UTC+1): inside 07:00–21:00, so 60 min are paid.
        Zone zone = zone(tariff(7, 21, "60.00"));
        Instant start = Instant.parse("2026-11-24T06:30:00Z");

        assertThat(calculator.price(zone, start, 60)).isEqualTo(price("60.00"));
    }

    @Test
    void springForwardChargesRealMinutes() {
        // 2026-03-29: at 02:00 Belgrade clocks jump to 03:00. Start 01:30, 60 real minutes → ends 03:30.
        // 01:30–02:00 (30 min) is outside the 03:00–04:00 tariff; 03:00–03:30 (30 min) is inside → 30.00.
        // Stepping by local time instead would end at 02:30 and charge nothing.
        Zone zone = zone(tariff(3, 4, "60.00"));

        assertThat(calculator.price(zone, belgrade(2026, 3, 29, 1, 30), 60)).isEqualTo(price("30.00"));
    }

    @Test
    void fallBackChargesTheRepeatedHourTwice() {
        // 2026-10-25: at 03:00 Belgrade clocks go back to 02:00, so 02:00–03:00 happens twice.
        // Start 01:30, 120 real minutes: 30 min before 02:00 (free), then 02:00–03:00 twice (90 min paid).
        Zone zone = zone(tariff(2, 3, "60.00"));

        assertThat(calculator.price(zone, belgrade(2026, 10, 25, 1, 30), 120)).isEqualTo(price("90.00"));
    }

    @Test
    void parkingThroughDaylightSavingChangeChargesRealDuration() {
        // All-day tariff: 60 real minutes cost 60 minutes, even though the clock moved by two hours.
        Zone zone = zone(tariff(0, 0, "60.00"));

        assertThat(calculator.price(zone, belgrade(2026, 3, 29, 1, 30), 60)).isEqualTo(price("60.00"));
    }

    // --- helpers ---

    private static Instant belgrade(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, ZoneId.of("Europe/Belgrade")).toInstant();
    }

    private static Zone zone(Tariff... tariffs) {
        return Zone.builder().code("T").tariffs(List.of(tariffs)).build();
    }

    private static Tariff tariff(int fromHour, int toHour, String pricePerHour) {
        return Tariff.builder().timeFrom(LocalTime.of(fromHour, 0)).timeTo(LocalTime.of(toHour, 0))
                .pricePerHour(new BigDecimal(pricePerHour)).build();
    }

    private static BigDecimal price(String amount) {
        return new BigDecimal(amount);
    }
}
