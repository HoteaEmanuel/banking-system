package com.example.api_gateway.config;

import com.example.api_gateway.security.JsonErrors;
import com.example.api_gateway.security.OriginCheckWebFilter;
import com.example.api_gateway.security.SessionSecurityContextRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import reactor.core.publisher.Mono;

/**
 * Who may call what through the gateway. Identity comes from the Redis session (SessionSecurityContextRepository),
 * the rules below decide per path. Order matters: the first matching rule wins.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http,
                                                         SessionSecurityContextRepository sessions,
                                                         AuthProperties props) {
        return http
                .securityContextRepository(sessions)
                .requestCache(c -> c.requestCache(NoOpServerRequestCache.getInstance()))
                .csrf(ServerHttpSecurity.CsrfSpec::disable) // cookie is SameSite=Strict + Origin check below, no form tokens at the gateway
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .addFilterAt(new OriginCheckWebFilter(props), SecurityWebFiltersOrder.CSRF)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((ex, err) -> JsonErrors.write(ex, HttpStatus.UNAUTHORIZED, "Not authenticated"))
                        .accessDeniedHandler((ex, err) -> JsonErrors.write(ex, HttpStatus.FORBIDDEN, "Forbidden")))
                .authorizeExchange(a -> a
                        .pathMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/health").permitAll()

                        // Internal service-to-service endpoints: never reachable through the gateway (transaction-service calls account-service directly).
                        .pathMatchers("/api/v1/accounts/*/deduct/**", "/api/v1/accounts/*/credit/**", "/api/v1/accounts/*/refund/**",
                                "/api/v1/accounts/*/internal/**").denyAll()

                        // Public: no session needed. The Stripe webhook is protected by the Stripe signature instead.
                        .pathMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/payments/webhook").permitAll()

                        // Admin only
                        .pathMatchers("/api/v1/auth/admin/**").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/accounts").hasRole("ADMIN")       // list of ALL accounts
                        .pathMatchers(HttpMethod.PATCH, "/api/v1/accounts/*/block").hasRole("ADMIN")

                        // Everything else needs a valid session
                        .anyExchange().authenticated())
                .build();
    }

    /** The gateway never checks credentials itself (auth-service does), so no authentication manager may accept any. */
    @Bean
    public ReactiveAuthenticationManager noCredentialAuthenticationManager() {
        return authentication -> Mono.empty();
    }

}
