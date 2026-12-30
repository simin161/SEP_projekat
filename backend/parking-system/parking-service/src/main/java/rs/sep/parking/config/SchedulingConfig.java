package rs.sep.parking.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Ukljucuje @Scheduled poslove (RefundJob, ReconciliationJob, SessionExpiryJob). Iskljucuje se sa sep.scheduling.enabled=false,
 * npr. u testovima koji ne treba da pokrecu pozadinske poslove.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "sep.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
