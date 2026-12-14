package com.example.auth_service.service;

import com.example.auth_service.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginThrottleTest {
    private static final Duration LOCKOUT = Duration.ofMinutes(15);

    @Mock StringRedisTemplate redis;
    @Mock ValueOperations<String, String> values;
    LoginThrottle throttle;

    @BeforeEach
    void setUp() {
        AuthProperties props = new AuthProperties(
                new AuthProperties.Session(Duration.ofMinutes(15), Duration.ofHours(8)),
                new AuthProperties.Cookie("SESSION", true),
                new AuthProperties.Login(5, LOCKOUT),
                new AuthProperties.BootstrapAdmin("", ""));
        throttle = new LoginThrottle(redis, props);
    }

    @Test
    void noFailuresMeansNotLocked() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("login-fail:a@x.com")).thenReturn(null);

        assertThat(throttle.isLocked("a@x.com")).isFalse();
    }

    @Test
    void belowTheLimitIsNotLocked() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("login-fail:a@x.com")).thenReturn("4");

        assertThat(throttle.isLocked("a@x.com")).isFalse();
    }

    @Test
    void atTheLimitIsLocked() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("login-fail:a@x.com")).thenReturn("5");

        assertThat(throttle.isLocked("a@x.com")).isTrue();
    }

    @Test
    void firstFailureStartsTheWindow() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment("login-fail:a@x.com")).thenReturn(1L);

        throttle.recordFailure("a@x.com");

        verify(redis).expire("login-fail:a@x.com", LOCKOUT);
    }

    @Test
    void failuresInTheMiddleDoNotExtendTheWindow() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment("login-fail:a@x.com")).thenReturn(3L);

        throttle.recordFailure("a@x.com");

        verify(redis, never()).expire(any(String.class), any(Duration.class));
    }

    @Test
    void theFailureThatReachesTheLimitRestartsTheLockoutWindow() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment("login-fail:a@x.com")).thenReturn(5L);

        throttle.recordFailure("a@x.com");

        verify(redis).expire("login-fail:a@x.com", LOCKOUT);
    }

    @Test
    void clearRemovesTheCounter() {
        throttle.clear("a@x.com");

        verify(redis).delete("login-fail:a@x.com");
    }
}
