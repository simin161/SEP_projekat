package rs.sep.bank.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

//Daje banci sat, ako nam token vazi do npr 18:15, banka mora da zna koliko je sati da bi proverila trajanje tokena
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}