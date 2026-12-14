package com.example.auth_service.service;

import com.example.auth_service.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionStoreTest {
    private static final Duration IDLE = Duration.ofMinutes(15);
    private static final Duration ABSOLUTE = Duration.ofHours(8);

    @Mock StringRedisTemplate redis;
    @Mock HashOperations<String, Object, Object> hash;
    @Mock SetOperations<String, String> set;
    SessionStore store;

    @BeforeEach
    void setUp() {
        AuthProperties props = new AuthProperties(
                new AuthProperties.Session(IDLE, ABSOLUTE), new AuthProperties.Cookie("SESSION", true),
                new AuthProperties.Login(5, Duration.ofMinutes(15)), new AuthProperties.BootstrapAdmin("", ""));
        store = new SessionStore(redis, props);
    }

    @SuppressWarnings("unchecked")
    @Test
    void createStoresTheDataUnderTheHashOfTheIdNeverTheIdItself() {
        when(redis.opsForHash()).thenReturn(hash);
        when(redis.opsForSet()).thenReturn(set);

        String id = store.create("u1", "ADMIN");

        String expectedKey = "session:" + SessionStore.sha256(id);
        ArgumentCaptor<Map<String, String>> fields = ArgumentCaptor.forClass(Map.class);
        verify(hash).putAll(org.mockito.ArgumentMatchers.eq(expectedKey), fields.capture());
        assertThat(fields.getValue()).containsEntry("userId", "u1").containsEntry("roles", "ADMIN");
        assertThat(Long.parseLong(fields.getValue().get("absoluteExpiry")))
                .isBetween(System.currentTimeMillis() + ABSOLUTE.toMillis() - 5_000, System.currentTimeMillis() + ABSOLUTE.toMillis() + 5_000);
        verify(redis).expire(expectedKey, IDLE);
        verify(set).add("user-sessions:u1", SessionStore.sha256(id));
        assertThat(expectedKey).doesNotContain(id);
    }

    @Test
    void sessionIdsAreLongAndDifferentEveryTime() {
        when(redis.opsForHash()).thenReturn(hash);
        when(redis.opsForSet()).thenReturn(set);

        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++) ids.add(store.create("u1", "CUSTOMER"));

        assertThat(ids).hasSize(50);
        // 32 random bytes = 256 bits, base64url without padding = 43 characters
        assertThat(ids).allSatisfy(id -> assertThat(id).hasSize(43).matches("[A-Za-z0-9_-]+"));
    }

    @Test
    void findOfNullOrBlankNeverTouchesRedis() {
        assertThat(store.find(null)).isEmpty();
        assertThat(store.find("  ")).isEmpty();
        verify(redis, never()).opsForHash();
    }

    @Test
    void findUnknownSessionIsEmpty() {
        when(redis.opsForHash()).thenReturn(hash);
        when(hash.entries("session:" + SessionStore.sha256("abc"))).thenReturn(Map.of());

        assertThat(store.find("abc")).isEmpty();
    }

    @Test
    void findReturnsUserAndRoles() {
        when(redis.opsForHash()).thenReturn(hash);
        long future = System.currentTimeMillis() + 60_000;
        when(hash.entries("session:" + SessionStore.sha256("abc")))
                .thenReturn(Map.of("userId", "u1", "roles", "CUSTOMER", "absoluteExpiry", Long.toString(future)));

        assertThat(store.find("abc")).contains(new SessionStore.Session("u1", "CUSTOMER"));
    }

    @Test
    void sessionPastItsAbsoluteLifetimeIsTreatedAsGone() {
        when(redis.opsForHash()).thenReturn(hash);
        long past = System.currentTimeMillis() - 1_000;
        when(hash.entries(anyString()))
                .thenReturn(Map.of("userId", "u1", "roles", "CUSTOMER", "absoluteExpiry", Long.toString(past)));

        Optional<SessionStore.Session> found = store.find("abc");

        assertThat(found).isEmpty();
    }

    @Test
    void deleteRemovesTheSessionAndItsEntryInTheUsersSet() {
        when(redis.opsForHash()).thenReturn(hash);
        when(redis.opsForSet()).thenReturn(set);
        String key = "session:" + SessionStore.sha256("abc");
        when(hash.get(key, "userId")).thenReturn("u1");

        store.delete("abc");

        verify(redis).delete(key);
        verify(set).remove("user-sessions:u1", SessionStore.sha256("abc"));
    }

    @Test
    void deleteOfBlankIdDoesNothing() {
        store.delete("");
        store.delete(null);

        verify(redis, never()).delete(anyString());
    }

    @Test
    void deleteAllForUserRemovesEverySessionAndTheSet() {
        when(redis.opsForSet()).thenReturn(set);
        when(set.members("user-sessions:u1")).thenReturn(Set.of("h1", "h2"));

        store.deleteAllForUser("u1");

        verify(redis).delete("session:h1");
        verify(redis).delete("session:h2");
        verify(redis).delete("user-sessions:u1");
    }

    @Test
    void deleteAllForUserWithNoSessionsStillClearsTheSet() {
        when(redis.opsForSet()).thenReturn(set);
        when(set.members("user-sessions:u1")).thenReturn(null);

        store.deleteAllForUser("u1");

        verify(redis).delete("user-sessions:u1");
        verify(redis, never()).delete(org.mockito.ArgumentMatchers.startsWith("session:"));
    }
}
