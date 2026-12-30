package rs.sep.parking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;

/**
 * @param extensionGrace how long after the end of a session a payment for its extension, started in time, is
 *                       still accepted; later ones are refunded
 */
@ConfigurationProperties(prefix = "sep.parking")
public record ParkingProperties(ZoneId timeZone, Duration orderPaymentTimeout, Duration extensionGrace) { }
