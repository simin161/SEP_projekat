package rs.sep.parking.common.components;

import org.springframework.stereotype.Component;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;
import rs.sep.parking.model.enums.SessionStatus;

import java.time.Duration;
import java.time.Instant;

@Component
public class ZoneRuleValidator {

    public static final String ZONE_INACTIVE = "ZONE_INACTIVE";
    public static final String DURATION_TOO_SHORT = "DURATION_TOO_SHORT";
    public static final String DURATION_TOO_LONG = "DURATION_TOO_LONG";
    public static final String DURATION_STEP = "DURATION_STEP";
    public static final String SESSION_NOT_ACTIVE = "SESSION_NOT_ACTIVE";
    public static final String EXTENSION_NOT_ALLOWED = "EXTENSION_NOT_ALLOWED";
    public static final String EXTENSION_COUNT_REACHED = "EXTENSION_COUNT_REACHED";
    public static final String MAX_PARKING_REACHED = "MAX_PARKING_REACHED";

    public void validateNewSession(Zone zone, int durationMinutes) {
        String code = zone.getCode();

        if (!zone.isActive()) {
            throw new RuleViolationException(ZONE_INACTIVE, "Zone " + code + " is not currently active.");
        }

        ZoneRule rule = zone.getRule();
        if (rule == null) {
            throw new IllegalStateException("Zone " + code + " has no rule");
        }

        if (durationMinutes < rule.getMinParkingMinutes()) {
            throw new RuleViolationException(DURATION_TOO_SHORT,
                    "Shortest duration in the zone " + code + " is " + rule.getMinParkingMinutes() + " min.");
        }
        if (durationMinutes > rule.getMaxParkingMinutes()) {
            throw new RuleViolationException(DURATION_TOO_LONG,
                    "Longest duration in the zone " + code + " is " + rule.getMaxParkingMinutes() + " min.");
        }
        if ((durationMinutes - rule.getMinParkingMinutes()) % rule.getParkingStepMinutes() != 0) {
            throw new RuleViolationException(DURATION_STEP,
                    "In the zone " + code + " duration goes in steps of " + rule.getParkingStepMinutes() + " min.");
        }
    }

    public void validateExtension(ParkingSession session, Zone zone, int additionalMinutes, Instant now) {
        int maxMinutes = maxExtensionMinutes(session, zone, now);
        String code = zone.getCode();
        int step = zone.getRule().getParkingStepMinutes();

        if (additionalMinutes < step) {
            throw new RuleViolationException(DURATION_TOO_SHORT,
                    "Shortest extension in the zone " + code + " is " + step + " min.");
        }
        if (additionalMinutes > maxMinutes) {
            throw new RuleViolationException(DURATION_TOO_LONG,
                    "This session can be extended by at most " + maxMinutes + " min.");
        }
        if (additionalMinutes % step != 0) {
            throw new RuleViolationException(DURATION_STEP,
                    "In the zone " + code + " extension goes in steps of " + step + " min.");
        }
    }

    /**
     * The longest extension the driver can buy now, always a whole number of steps. Throws when the session
     * cannot be extended at all, so the caller learns why.
     */
    public int maxExtensionMinutes(ParkingSession session, Zone zone, Instant now) {
        if (session.getStatus() != SessionStatus.ACTIVE || !session.getEndAt().isAfter(now)) {
            throw new RuleViolationException(SESSION_NOT_ACTIVE, "Only an active parking session can be extended.");
        }

        String code = zone.getCode();
        if (!zone.isActive()) {
            throw new RuleViolationException(ZONE_INACTIVE, "Zone " + code + " is not currently active.");
        }

        ZoneRule rule = zone.getRule();
        if (rule == null) {
            throw new IllegalStateException("Zone " + code + " has no rule");
        }
        if (!rule.isExtensionsAllowed()) {
            throw new RuleViolationException(EXTENSION_NOT_ALLOWED,
                    "Parking in the zone " + code + " cannot be extended.");
        }
        // No limit in the rule means any number of extensions.
        Integer maxCount = rule.getMaxExtensionCount();
        if (maxCount != null && session.getExtensionsCount() >= maxCount) {
            throw new RuleViolationException(EXTENSION_COUNT_REACHED,
                    "In the zone " + code + " a session can be extended at most " + maxCount + " time(s).");
        }

        // The zone limit is for the whole stay, so the time already bought counts too.
        long bought = Duration.between(session.getStartAt(), session.getEndAt()).toMinutes();
        long left = Math.min(rule.getMaxMinutesPerExtension(), rule.getMaxParkingMinutes() - bought);
        int step = rule.getParkingStepMinutes();
        if (left < step) {
            throw new RuleViolationException(MAX_PARKING_REACHED,
                    "Longest parking in the zone " + code + " is " + rule.getMaxParkingMinutes()
                            + " min, so this session cannot be extended.");
        }
        return (int) (left - left % step);
    }
}
