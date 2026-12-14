package com.example.api_gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/** Must match the auth-service settings of the same names. */
@ConfigurationProperties("auth")
public record AuthProperties(
        @DefaultValue Session session,
        @DefaultValue Cookie cookie,
        @DefaultValue("http://localhost:8080,http://localhost:3000,http://localhost:5173") List<String> allowedOrigins) {
    public record Session(@DefaultValue("15m") Duration idleTimeout) {}
    public record Cookie(@DefaultValue("SESSION") String name) {}
}
