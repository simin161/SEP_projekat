package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import rs.sep.parking.common.components.PriceCalculator;
import rs.sep.parking.common.components.ZoneRuleValidator;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Tariff;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.repositories.ZoneRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_STEP;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_TOO_LONG;
import static rs.sep.parking.common.components.ZoneRuleValidator.ZONE_INACTIVE;
import static rs.sep.parking.service.ZoneService.FREE_PERIOD;

@ExtendWith(MockitoExtension.class)
class ZoneServiceQuoteTest {

    private static final ZoneId BELGRADE = ZoneId.of("Europe/Belgrade");

    @Mock
    ZoneRepository zoneRepository;

    ZoneService service;

    @BeforeEach
    void setUp() {
        service = new ZoneService(zoneRepository, new ZoneRuleValidator(),
                new PriceCalculator(new ParkingProperties(BELGRADE, Duration.ofMinutes(15), Duration.ofMinutes(4))));
    }

    @Test
    void quotesG1AcrossItsDayTariff() {
        Zone g1 = g1();
        Instant start = belgrade(20, 30);

        PriceQuote quote = service.quote(g1.getId(), 60, start);

        assertThat(quote.zoneId()).isEqualTo(g1.getId());
        assertThat(quote.durationMinutes()).isEqualTo(60);
        assertThat(quote.amount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(quote.currency()).isEqualTo("RSD");
        assertThat(quote.startAt()).isEqualTo(start);
        assertThat(quote.endAt()).isEqualTo(belgrade(21, 30));
    }

    @Test
    void quotesG1AcrossDayAndNightTariffs() {
        Zone g1 = g1();

        assertThat(service.quote(g1.getId(), 120, belgrade(21, 0)).amount()).isEqualTo(new BigDecimal("140.00"));
    }

    @Test
    void quotesZ1OnlyForPaidMinutes() {
        Zone z1 = z1();
        Instant start = belgrade(20, 30);

        PriceQuote quote = service.quote(z1.getId(), 60, start);

        assertThat(quote.amount()).isEqualTo(new BigDecimal("60.00"));
        assertThat(quote.endAt()).isEqualTo(belgrade(21, 30));
    }

    @Test
    void quotesInZoneCurrency() {
        Zone a1 = zone("A1", "EUR", true, rule(60, 1440, 60), tariff(0, 0, "2.50"));

        PriceQuote quote = service.quote(a1.getId(), 120, belgrade(10, 0));

        assertThat(quote.amount()).isEqualTo(new BigDecimal("5.00"));
        assertThat(quote.currency()).isEqualTo("EUR");
    }

    @Test
    void freePeriodIsRejected() {
        Zone z1 = z1();

        assertThatThrownBy(() -> service.quote(z1.getId(), 30, belgrade(21, 30)))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", FREE_PERIOD)
                .hasMessage("Parking in the zone Z1 is free during this period.");
    }

    @Test
    void ruleViolationIsReportedBeforePricing() {
        Zone z1 = z1();

        assertThatThrownBy(() -> service.quote(z1.getId(), 20, belgrade(21, 30)))
                .hasFieldOrPropertyWithValue("code", DURATION_STEP);
    }

    @Test
    void durationAboveZoneMaximumIsRejected() {
        Zone z1 = z1();

        assertThatThrownBy(() -> service.quote(z1.getId(), 90, belgrade(10, 0)))
                .hasFieldOrPropertyWithValue("code", DURATION_TOO_LONG);
    }

    @Test
    void inactiveZoneIsRejected() {
        Zone closed = zone("Z9", "RSD", false, rule(15, 60, 15), tariff(7, 21, "120.00"));

        assertThatThrownBy(() -> service.quote(closed.getId(), 30, belgrade(10, 0)))
                .hasFieldOrPropertyWithValue("code", ZONE_INACTIVE);
    }

    @Test
    void unknownZoneIsNotFound() {
        UUID unknown = UUID.randomUUID();
        given(zoneRepository.findWithDetailsById(unknown)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.quote(unknown, 30, belgrade(10, 0)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void extensionIsPricedFromTheEndOfThePaidTime() {
        Zone g1 = extendableG1();
        ParkingSession session = session(g1, belgrade(20, 0), belgrade(22, 0));

        // Bought at 20:30 by day, but the added hour is 22:00-23:00, at the night price.
        PriceQuote quote = service.quoteExtension(session, 60, belgrade(20, 30));

        assertThat(quote.amount()).isEqualTo(new BigDecimal("40.00"));
        assertThat(quote.currency()).isEqualTo("RSD");
        assertThat(quote.zoneId()).isEqualTo(g1.getId());
        assertThat(quote.startAt()).isEqualTo(belgrade(22, 0));
        assertThat(quote.endAt()).isEqualTo(belgrade(23, 0));
    }

    @Test
    void extensionAgainstTheRulesIsNotPriced() {
        ParkingSession session = session(extendableG1(), belgrade(20, 0), belgrade(22, 0));

        assertThatThrownBy(() -> service.quoteExtension(session, 90, belgrade(20, 30)))
                .hasFieldOrPropertyWithValue("code", DURATION_STEP);
    }

    @Test
    void extensionInsideTheFreePeriodIsRejected() {
        ZoneRule rule = rule(15, 60, 15);
        rule.setExtensionsAllowed(true);
        rule.setMaxMinutesPerExtension(30);
        Zone zone = zone("Z1", "RSD", true, rule, tariff(7, 21, "120.00"));
        ParkingSession session = session(zone, belgrade(20, 30), belgrade(21, 0));

        assertThatThrownBy(() -> service.quoteExtension(session, 15, belgrade(20, 45)))
                .hasFieldOrPropertyWithValue("code", FREE_PERIOD);
    }

    private Zone extendableG1() {
        ZoneRule rule = rule(60, 1440, 60);
        rule.setExtensionsAllowed(true);
        rule.setMaxMinutesPerExtension(1440);
        return zone("G1", "RSD", true, rule, tariff(7, 22, "100.00"), tariff(22, 7, "40.00"));
    }

    private static ParkingSession session(Zone zone, Instant start, Instant end) {
        return ParkingSession.builder().zone(zone).status(SessionStatus.ACTIVE).startAt(start).endAt(end).build();
    }

    private Zone z1() {
        return zone("Z1", "RSD", true, rule(15, 60, 15), tariff(7, 21, "120.00"));
    }

    private Zone g1() {
        return zone("G1", "RSD", true, rule(60, 1440, 60), tariff(7, 22, "100.00"), tariff(22, 7, "40.00"));
    }

    private Zone zone(String code, String currency, boolean active, ZoneRule rule, Tariff... tariffs) {
        UUID id = UUID.randomUUID();
        Zone zone = mock(Zone.class, withSettings().strictness(Strictness.LENIENT));
        given(zone.getId()).willReturn(id);
        given(zone.getCode()).willReturn(code);
        given(zone.getCurrency()).willReturn(currency);
        given(zone.isActive()).willReturn(active);
        given(zone.getRule()).willReturn(rule);
        given(zone.getTariffs()).willReturn(List.of(tariffs));
        given(zoneRepository.findWithDetailsById(id)).willReturn(Optional.of(zone));
        return zone;
    }

    private static ZoneRule rule(int min, int max, int step) {
        return ZoneRule.builder().minParkingMinutes(min).maxParkingMinutes(max).parkingStepMinutes(step).build();
    }

    private static Tariff tariff(int fromHour, int toHour, String pricePerHour) {
        return Tariff.builder().timeFrom(LocalTime.of(fromHour, 0)).timeTo(LocalTime.of(toHour, 0))
                .pricePerHour(new BigDecimal(pricePerHour)).build();
    }

    private static Instant belgrade(int hour, int minute) {
        return ZonedDateTime.of(2026, 11, 24, hour, minute, 0, 0, BELGRADE).toInstant();
    }
}
