package com.example.account_service.security;

import com.example.common.security.GatewaySecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what, per path. Same rules as the gateway (defence in depth); per-account ownership is checked in
 * AccountService because it depends on the account's owner. The first matching rule wins.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return GatewaySecurity.baseline(http)
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        // Internal endpoints called by transaction-service (no user behind them). The gateway denies them to the outside.
                        .requestMatchers(HttpMethod.PUT, "/api/v1/accounts/*/deduct", "/api/v1/accounts/*/credit",
                                "/api/v1/accounts/*/refund").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts/*/internal/balance").permitAll()   // fraud-service
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts/*/internal/contact").permitAll()   // notification-service
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts").hasRole("ADMIN")            // every account
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/accounts/*/block").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .build();
    }
}
