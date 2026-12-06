package rs.sep.plugin.card.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Vreme kao bean: u testovima se zameni fiksnim satom (X-Timestamp, PSP_TIMESTAMP, istek). */
@Configuration(proxyBeanMethods = false)
class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
