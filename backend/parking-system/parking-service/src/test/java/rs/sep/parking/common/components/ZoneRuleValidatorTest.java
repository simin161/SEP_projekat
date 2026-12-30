package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;
import rs.sep.parking.model.enums.SessionStatus;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_STEP;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_TOO_LONG;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_TOO_SHORT;
import static rs.sep.parking.common.components.ZoneRuleValidator.EXTENSION_COUNT_REACHED;
import static rs.sep.parking.common.components.ZoneRuleValidator.EXTENSION_NOT_ALLOWED;
import static rs.sep.parking.common.components.ZoneRuleValidator.MAX_PARKING_REACHED;
import static rs.sep.parking.common.components.ZoneRuleValidator.SESSION_NOT_ACTIVE;
import static rs.sep.parking.common.components.ZoneRuleValidator.ZONE_INACTIVE;

class ZoneRuleValidatorTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

    private final ZoneRuleValidator validator = new ZoneRuleValidator();

    private final Zone z1 = zone("Z1", true, 15, 60, 15);

    @ParameterizedTest
    @ValueSource(ints = {15, 30, 45, 60})
    void acceptsEveryAllowedDuration(int minutes) {
        assertThatNoException().isThrownBy(() -> validator.validateNewSession(z1, minutes));
    }

    @ParameterizedTest
    @CsvSource({
            "0,   DURATION_TOO_SHORT",
            "10,  DURATION_TOO_SHORT",
            "14,  DURATION_TOO_SHORT",
            "61,  DURATION_TOO_LONG",
            "75,  DURATION_TOO_LONG",
            "20,  DURATION_STEP",
            "59,  DURATION_STEP"
    })
    void rejectsDurationAgainstRules(int minutes, String code) {
        assertThatThrownBy(() -> validator.validateNewSession(z1, minutes))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    @Test
    void messageNamesTheZoneAndTheLimit() {
        assertThatThrownBy(() -> validator.validateNewSession(z1, 10))
                .hasMessage("Shortest duration in the zone Z1 is 15 min.");
        assertThatThrownBy(() -> validator.validateNewSession(z1, 75))
                .hasMessage("Longest duration in the zone Z1 is 60 min.");
        assertThatThrownBy(() -> validator.validateNewSession(z1, 20))
                .hasMessage("In the zone Z1 duration goes in steps of 15 min.");
    }

    @Test
    void rejectsInactiveZone() {
        Zone inactive = zone("Z3", false, 30, 180, 30);

        assertThatThrownBy(() -> validator.validateNewSession(inactive, 60))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", ZONE_INACTIVE)
                .hasMessage("Zone Z3 is not currently active.");
    }

    @Test
    void inactiveZoneIsReportedBeforeDurationProblems() {
        Zone inactive = zone("Z3", false, 30, 180, 30);

        assertThatThrownBy(() -> validator.validateNewSession(inactive, 5))
                .hasFieldOrPropertyWithValue("code", ZONE_INACTIVE);
    }

    @Test
    void stepsAreCountedFromTheMinimum() {
        Zone zone = zone("X", true, 20, 50, 15);

        assertThatNoException().isThrownBy(() -> validator.validateNewSession(zone, 20));
        assertThatNoException().isThrownBy(() -> validator.validateNewSession(zone, 35));
        assertThatNoException().isThrownBy(() -> validator.validateNewSession(zone, 50));
        assertThatThrownBy(() -> validator.validateNewSession(zone, 30))
                .hasFieldOrPropertyWithValue("code", DURATION_STEP);
    }

    @Test
    void fullDayGarageAcceptsWholeHoursUpTo24() {
        Zone g1 = zone("G1", true, 60, 1440, 60);

        assertThatNoException().isThrownBy(() -> validator.validateNewSession(g1, 60));
        assertThatNoException().isThrownBy(() -> validator.validateNewSession(g1, 1440));
        assertThatThrownBy(() -> validator.validateNewSession(g1, 90))
                .hasFieldOrPropertyWithValue("code", DURATION_STEP);
        assertThatThrownBy(() -> validator.validateNewSession(g1, 1500))
                .hasFieldOrPropertyWithValue("code", DURATION_TOO_LONG);
    }

    @Test
    void negativeDurationIsTooShort() {
        assertThatThrownBy(() -> validator.validateNewSession(z1, -15))
                .hasFieldOrPropertyWithValue("code", DURATION_TOO_SHORT);
    }

    @Test
    void zoneWithoutRuleIsADataErrorNotAUserError() {
        Zone broken = Zone.builder().code("BROKEN").active(true).build();

        assertThatThrownBy(() -> validator.validateNewSession(broken, 30))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 90, 120})
    void acceptsExtensionInStepsUpToTheMaximum(int minutes) {
        assertThatNoException().isThrownBy(
                () -> validator.validateExtension(session(30, 0), extendable(null, 120), minutes, NOW));
    }

    @ParameterizedTest
    @CsvSource({
            "-30, DURATION_TOO_SHORT",
            "0,   DURATION_TOO_SHORT",
            "29,  DURATION_TOO_SHORT",
            "45,  DURATION_STEP",
            "121, DURATION_TOO_LONG",
            "150, DURATION_TOO_LONG"
    })
    void rejectsExtensionLengthAgainstRules(int minutes, String code) {
        assertThatThrownBy(() -> validator.validateExtension(session(30, 0), extendable(null, 120), minutes, NOW))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    @Test
    void timeAlreadyBoughtCountsTowardsTheZoneMaximum() {
        // The zone allows 180 min in total and 120 per extension.
        assertThat(validator.maxExtensionMinutes(session(60, 0), extendable(null, 120), NOW)).isEqualTo(120);
        assertThat(validator.maxExtensionMinutes(session(120, 0), extendable(null, 120), NOW)).isEqualTo(60);
        assertRejected(MAX_PARKING_REACHED, session(180, 1), extendable(null, 120));
    }

    @Test
    void maximumIsRoundedDownToAWholeStep() {
        assertThat(validator.maxExtensionMinutes(session(30, 0), extendable(null, 100), NOW)).isEqualTo(90);
    }

    @Test
    void extensionCountIsLimitedOnlyWhenTheRuleHasALimit() {
        assertThat(validator.maxExtensionMinutes(session(60, 1), extendable(2, 60), NOW)).isEqualTo(60);
        assertRejected(EXTENSION_COUNT_REACHED, session(60, 2), extendable(2, 60));
        assertThat(validator.maxExtensionMinutes(session(60, 50), extendable(null, 60), NOW)).isEqualTo(60);
    }

    @Test
    void zoneWithoutExtensionsRejectsThem() {
        assertRejected(EXTENSION_NOT_ALLOWED, session(30, 0), z1);
    }

    @Test
    void inactiveZoneRejectsExtension() {
        Zone inactive = extendable(null, 120);
        inactive.setActive(false);

        assertRejected(ZONE_INACTIVE, session(30, 0), inactive);
    }

    @Test
    void sessionCanBeExtendedOnlyBeforeItsEnd() {
        ParkingSession lastSecond = session(30, 0);
        lastSecond.setEndAt(NOW.plusSeconds(1));
        assertThat(validator.maxExtensionMinutes(lastSecond, extendable(null, 120), NOW)).isEqualTo(120);

        // Its time is up even if nothing has changed the status yet.
        ParkingSession ended = session(30, 0);
        ended.setEndAt(NOW);
        assertRejected(SESSION_NOT_ACTIVE, ended, extendable(null, 120));

        ParkingSession expired = session(30, 0);
        expired.setStatus(SessionStatus.EXPIRED);
        assertRejected(SESSION_NOT_ACTIVE, expired, extendable(null, 120));
    }

    private void assertRejected(String code, ParkingSession session, Zone zone) {
        assertThatThrownBy(() -> validator.validateExtension(session, zone, 30, NOW))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    /** An active session with the given minutes already bought. */
    private static ParkingSession session(int boughtMinutes, int extensionsCount) {
        Instant start = NOW.minusSeconds(60);
        return ParkingSession.builder().status(SessionStatus.ACTIVE).startAt(start)
                .endAt(start.plus(Duration.ofMinutes(boughtMinutes))).extensionsCount(extensionsCount).build();
    }

    /** 30 to 180 min in steps of 30. */
    private static Zone extendable(Integer maxCount, int maxPerExtension) {
        Zone zone = zone("Z3", true, 30, 180, 30);
        zone.getRule().setExtensionsAllowed(true);
        zone.getRule().setMaxExtensionCount(maxCount);
        zone.getRule().setMaxMinutesPerExtension(maxPerExtension);
        return zone;
    }

    private static Zone zone(String code, boolean active, int min, int max, int step) {
        ZoneRule rule = ZoneRule.builder()
                .minParkingMinutes(min)
                .maxParkingMinutes(max)
                .parkingStepMinutes(step)
                .build();
        return Zone.builder().code(code).active(active).rule(rule).build();
    }
}
