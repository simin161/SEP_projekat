package rs.sep.bank.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import jakarta.servlet.DispatcherType;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/mobile/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/psp/payment-forms").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/psp/payment-forms/status").permitAll()
                        // Refundacija: HMAC potpis proverava RefundController.
                        .requestMatchers(HttpMethod.POST, "/api/psp/refunds").permitAll()
                        // Stranica za unos kartice (pregledac kupca, bez tokena; pristup stiti potpisan link)
                        .requestMatchers(HttpMethod.GET, "/pay/card/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/pay/card/*").permitAll()
                        .requestMatchers("/api/mobile/**").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}
