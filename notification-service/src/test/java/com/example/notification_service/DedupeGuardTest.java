package com.example.notification_service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DedupeGuardTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final DedupeGuard guard = new DedupeGuard(redis, Duration.ofDays(1));

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    void theFirstClaimWinsAndSetsAnExpiringMarker() {
        when(ops.setIfAbsent("notification:sent:otp:t1:111", "1", Duration.ofDays(1))).thenReturn(true);

        assertThat(guard.claim("otp:t1:111")).isTrue();
    }

    @Test
    void aSecondClaimForTheSameEventLoses() {
        when(ops.setIfAbsent("notification:sent:otp:t1:111", "1", Duration.ofDays(1))).thenReturn(false);

        assertThat(guard.claim("otp:t1:111")).isFalse();
    }

    @Test
    void releaseDeletesTheMarker() {
        guard.release("otp:t1:111");

        verify(redis).delete("notification:sent:otp:t1:111");
    }

    @Test
    void whenRedisIsDownItFailsOpenBecauseADuplicateBeatsAMissingOtp() {
        when(ops.setIfAbsent("notification:sent:otp:t1:111", "1", Duration.ofDays(1))).thenThrow(new IllegalStateException("redis down"));

        assertThat(guard.claim("otp:t1:111")).isTrue();
    }
}
