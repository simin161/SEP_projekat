package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_STEP;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_TOO_LONG;
import static rs.sep.parking.common.components.ZoneRuleValidator.DURATION_TOO_SHORT;
import static rs.sep.parking.common.components.ZoneRuleValidator.ZONE_INACTIVE;

class ZoneRuleValidatorTest {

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

    private static Zone zone(String code, boolean active, int min, int max, int step) {
        ZoneRule rule = ZoneRule.builder()
                .minParkingMinutes(min)
                .maxParkingMinutes(max)
                .parkingStepMinutes(step)
                .build();
        return Zone.builder().code(code).active(active).rule(rule).build();
    }
}
