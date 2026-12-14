package com.example.auth_service.service;

import com.example.auth_service.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Per-account failed-login counter (the gateway rate limit covers the per-IP side). */
@Component
@RequiredArgsConstructor
public class LoginThrottle {
    private static final String PREFIX = "login-fail:";
    private final StringRedisTemplate redis;
    private final AuthProperties props;

    public boolean isLocked(String email) {
        String v = redis.opsForValue().get(PREFIX + email);
        return v != null && Long.parseLong(v) >= props.login().maxFailures();
    }

    public void recordFailure(String email) {
        String key = PREFIX + email;
        Long n = redis.opsForValue().increment(key);
        // The lockout window starts at the failure that reaches the limit; earlier failures expire on the same window.
        if (n != null && (n == 1 || n == props.login().maxFailures())) redis.expire(key, props.login().lockout());
    }

    public void clear(String email) {
        redis.delete(PREFIX + email);
    }
}
