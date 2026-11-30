package rs.sep.parking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;

@ConfigurationProperties(prefix = "sep.parking")
public record ParkingProperties(ZoneId timeZone, Duration orderPaymentTimeout) { }
