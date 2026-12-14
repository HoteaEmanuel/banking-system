package com.example.common.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The part of the security setup every service shares. A service calls {@link #baseline(HttpSecurity)} and then
 * adds its own authorizeHttpRequests rules (the first matching rule wins, end with anyRequest()).
 */
public final class GatewaySecurity {
    private GatewaySecurity() {}

    public static HttpSecurity baseline(HttpSecurity http) throws Exception {
        return http
                .csrf(c -> c.disable())          // no browser sessions or forms here, callers are the gateway and other services
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(c -> c.disable())
                .formLogin(c -> c.disable())
                .logout(c -> c.disable())
                .addFilterBefore(new GatewayIdentityFilter(), UsernamePasswordAuthenticationFilter.class)
                // Errors raised with sendError (e.g. ResponseStatusException, a missing header) are re-dispatched to /error,
                // which passes through this chain again: without this rule every such error would turn into a 401.
                // This rule comes first; the service adds its own rules after calling baseline().
                .authorizeHttpRequests(a -> a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> json(res, HttpStatus.UNAUTHORIZED, "Not authenticated"))
                        .accessDeniedHandler((req, res, ex) -> json(res, HttpStatus.FORBIDDEN, "Forbidden")));
    }

    private static void json(HttpServletResponse res, HttpStatus status, String message) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getOutputStream().write(("{\"status\":" + status.value() + ",\"error\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
