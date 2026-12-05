package rs.sep.parking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import rs.sep.parking.model.Tariff;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ZoneResponse(UUID id,
                           String code,
                           String name,
                           String location,
                           String currency,
                           RuleResponse rule,
                           List<TariffResponse> tariffs) {

    public static ZoneResponse from(Zone zone) {
        return new ZoneResponse(zone.getId(),
                zone.getCode(),
                zone.getName(),
                zone.getLocation(),
                zone.getCurrency(),
                RuleResponse.from(zone.getRule()),
                zone.getTariffs().stream().map(TariffResponse::from).toList());
    }

    public record RuleResponse(int minParkingMinutes,
                               int maxParkingMinutes,
                               int parkingStepMinutes,
                               boolean extensionsAllowed,
                               Integer maxExtensionCount,
                               int maxMinutesPerExtension) {

        public static RuleResponse from(ZoneRule rule) {
            return new RuleResponse(rule.getMinParkingMinutes(),
                    rule.getMaxParkingMinutes(),
                    rule.getParkingStepMinutes(),
                    rule.isExtensionsAllowed(),
                    rule.getMaxExtensionCount(),
                    rule.getMaxMinutesPerExtension());
        }
    }

    public record TariffResponse(@JsonFormat(pattern = "HH:mm") LocalTime billingFrom,
                                 @JsonFormat(pattern = "HH:mm") LocalTime billingTo,
                                 BigDecimal pricePerHour) {
        public static TariffResponse from(Tariff tariff) {
            return new TariffResponse(tariff.getTimeFrom(), tariff.getTimeTo(), tariff.getPricePerHour());
        }
    }
}
