package rs.sep.plugin.card.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Ukljucuje @Scheduled poslove (outbox publisher, kasnije reconciler).
 * sep.scheduling.enabled=false ih gasi (npr. u testovima koji podizu ceo kontekst).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "sep.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
