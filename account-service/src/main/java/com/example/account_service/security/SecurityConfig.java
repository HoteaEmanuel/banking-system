package com.example.account_service.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.nio.charset.StandardCharsets;

/**
 * Who may call what, per path. Same rules as the gateway (defence in depth); per-account ownership is checked in
 * AccountService because it depends on the account's owner. The first matching rule wins.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(c -> c.disable())          // no browser sessions or forms here, callers are the gateway and other services
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(c -> c.disable())
                .formLogin(c -> c.disable())
                .logout(c -> c.disable())
                .addFilterBefore(new GatewayIdentityFilter(), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> json(res, HttpStatus.UNAUTHORIZED, "Not authenticated"))
                        .accessDeniedHandler((req, res, ex) -> json(res, HttpStatus.FORBIDDEN, "Forbidden")))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/health").permitAll()
                        // Internal endpoints called by transaction-service (no user behind them). The gateway denies them to the outside.
                        .requestMatchers(HttpMethod.PUT, "/api/v1/accounts/*/deduct", "/api/v1/accounts/*/credit",
                                "/api/v1/accounts/*/refund").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts").hasRole("ADMIN")            // every account
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/accounts/*/block").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .build();
    }

    /** Credentials are never checked here (the gateway did), so keep Spring Boot from generating a default user. */
    @Bean
    public AuthenticationManager noCredentialAuthenticationManager() {
        return authentication -> null;
    }

    private static void json(jakarta.servlet.http.HttpServletResponse res, HttpStatus status, String message) throws java.io.IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getOutputStream().write(("{\"status\":" + status.value() + ",\"error\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
