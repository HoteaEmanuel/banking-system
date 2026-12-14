package com.example.notification_service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Remembers which (event, account) pairs were already emailed, so Kafka redelivering an event (or a retry after a
 * partial failure) does not send the same email twice. Claim first, release if the send fails so the retry can send.
 * If Redis is down it fails open: a duplicate email is better than a missing OTP.
 */
@Component
@Slf4j
public class DedupeGuard {
    private final StringRedisTemplate redis;
    private final Duration ttl;

    public DedupeGuard(StringRedisTemplate redis, @Value("${notification.dedupe-ttl:1d}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    /** @return true if the caller may send (nobody claimed it before), false if it was already sent or is being sent */
    public boolean claim(String key) {
        try {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(key), "1", ttl));
        } catch (RuntimeException e) {
            log.warn("Duplicate check unavailable ({}), sending anyway", e.getMessage());
            return true;
        }
    }

    /** Called when the send failed, so the retry is allowed through. */
    public void release(String key) {
        try {
            redis.delete(key(key));
        } catch (RuntimeException e) {
            log.warn("Could not release {}: {}", key, e.getMessage());
        }
    }

    private static String key(String k) {
        return "notification:sent:" + k;
    }
}
