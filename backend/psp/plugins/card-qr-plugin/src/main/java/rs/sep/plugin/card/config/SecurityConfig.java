package rs.sep.plugin.card.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health/**").permitAll()
                        // Registar plug-inova u PSP-u: javni opis metoda i valuta, bez potpisa.
                        .requestMatchers(HttpMethod.GET, "/capabilities").permitAll()
                        // PSP -> plug-in: autentikacija je HMAC potpis, proverava ga kontroler (PspRequestVerifier).
                        .requestMatchers(HttpMethod.POST, "/api/v1/attempts").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/attempts/*").permitAll()
                        // PSP -> plug-in, refundacija: isti HMAC potpis, proverava RefundController.
                        .requestMatchers(HttpMethod.POST, "/api/v1/refunds").permitAll()
                        // Banka -> plug-in: callback nije potpisan; ishod se potvrdjuje potpisanim upitom
                        // za status u banci (CallbackService), pa lazni callback ne moze da zatvori placanje.
                        .requestMatchers(HttpMethod.POST, "/api/v1/bank/callbacks").permitAll()
                        // Da neocekivana greska vrati 500, a ne 403 (Spring prosledi gresku na /error).
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())
                .build();
    }
}
