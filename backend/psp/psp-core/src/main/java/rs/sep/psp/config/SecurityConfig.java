package rs.sep.psp.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.SessionAuthFilter;
import rs.sep.psp.security.SessionService;

import java.io.IOException;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionService sessionService) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new SessionAuthFilter(sessionService), AnonymousAuthenticationFilter.class)
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) ->
                                writeProblem(response, 401, "auth.unauthenticated", "Authentication required"))
                        .accessDeniedHandler((request, response, e) ->
                                writeProblem(response, 403, "auth.forbidden", "Access denied")))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments").permitAll()
                        // Payment status: PaymentController checks the merchant's HMAC signature.
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments").permitAll()
                        // Refundacija: HMAC potpis prodavca proverava RefundController.
                        .requestMatchers(HttpMethod.POST, "/api/v1/refunds").permitAll()
                        .requestMatchers("/checkout.html").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/checkout/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/checkout/*/attempts").permitAll()
                        .requestMatchers("/api/auth/**").authenticated()
                        .requestMatchers("/api/admin/**").hasRole(Role.SUPER_ADMIN.name())
                        .requestMatchers("/api/merchant/**").hasRole(Role.MERCHANT_ADMIN.name())
                        .anyRequest().denyAll())
                .build();
    }

    private static void writeProblem(HttpServletResponse response, int status, String code, String detail)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("""
                {"status":%d,"code":"%s","detail":"%s"}""".formatted(status, code, detail));
    }
}
