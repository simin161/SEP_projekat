package rs.sep.parking.common.components;

import org.springframework.stereotype.Component;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;

@Component
public class ZoneRuleValidator {

    public static final String ZONE_INACTIVE = "ZONE_INACTIVE";
    public static final String DURATION_TOO_SHORT = "DURATION_TOO_SHORT";
    public static final String DURATION_TOO_LONG = "DURATION_TOO_LONG";
    public static final String DURATION_STEP = "DURATION_STEP";

    public void validateNewSession(Zone zone, int durationMinutes) {
        String code = zone.getCode();

        if (!zone.isActive()) {
            throw new RuleViolationException(ZONE_INACTIVE, "Zona " + code + " trenutno nije aktivna.");
        }

        ZoneRule rule = zone.getRule();
        if (rule == null) {
            throw new IllegalStateException("Zone " + code + " has no rule");
        }

        if (durationMinutes < rule.getMinParkingMinutes()) {
            throw new RuleViolationException(DURATION_TOO_SHORT,
                    "Najkraće trajanje u zoni " + code + " je " + rule.getMinParkingMinutes() + " min.");
        }
        if (durationMinutes > rule.getMaxParkingMinutes()) {
            throw new RuleViolationException(DURATION_TOO_LONG,
                    "Najduže trajanje u zoni " + code + " je " + rule.getMaxParkingMinutes() + " min.");
        }
        if ((durationMinutes - rule.getMinParkingMinutes()) % rule.getParkingStepMinutes() != 0) {
            throw new RuleViolationException(DURATION_STEP,
                    "U zoni " + code + " trajanje ide u koracima od " + rule.getParkingStepMinutes() + " min.");
        }
    }
}
