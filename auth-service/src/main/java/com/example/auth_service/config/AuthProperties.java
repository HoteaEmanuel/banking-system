package com.example.auth_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("auth")
public record AuthProperties(Session session, Cookie cookie, Login login, BootstrapAdmin bootstrapAdmin) {
    public record Session(@DefaultValue("15m") Duration idleTimeout, @DefaultValue("8h") Duration absoluteLifetime) {}
    public record Cookie(@DefaultValue("SESSION") String name, @DefaultValue("true") boolean secure) {}
    public record Login(@DefaultValue("5") int maxFailures, @DefaultValue("15m") Duration lockout) {}
    public record BootstrapAdmin(String email, String password) {}
}
