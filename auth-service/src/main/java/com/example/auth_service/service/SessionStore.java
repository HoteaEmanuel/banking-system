package com.example.auth_service.service;

import com.example.auth_service.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Server-side sessions in Redis. The api-gateway reads the same keys (keep the layout in sync with its SessionAuthFilter):
 *   session:{sha256(id)}        hash {userId, roles, absoluteExpiry(epoch ms)}, TTL = idle timeout
 *   user-sessions:{userId}      set of sha256(id), used to kill every session of a user
 * Only the hash of the session id is stored, so reading Redis does not give anyone a usable cookie.
 */
@Component
@RequiredArgsConstructor
public class SessionStore {
    public static final String SESSION_PREFIX = "session:";
    public static final String USER_SESSIONS_PREFIX = "user-sessions:";

    private final StringRedisTemplate redis;
    private final AuthProperties props;
    private final SecureRandom random = new SecureRandom();

    public record Session(String userId, String roles) {}

    /** Creates a new session (always a fresh id, so a pre-login id can never be fixated). Returns the raw id for the cookie. */
    public String create(String userId, String roles) {
        byte[] bytes = new byte[32]; // 256 bits
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = sha256(id);
        long absoluteExpiry = System.currentTimeMillis() + props.session().absoluteLifetime().toMillis();

        Map<String, String> fields = new HashMap<>();
        fields.put("userId", userId);
        fields.put("roles", roles);
        fields.put("absoluteExpiry", Long.toString(absoluteExpiry));

        String key = SESSION_PREFIX + hash;
        redis.opsForHash().putAll(key, fields);
        redis.expire(key, props.session().idleTimeout());

        String setKey = USER_SESSIONS_PREFIX + userId;
        redis.opsForSet().add(setKey, hash);
        redis.expire(setKey, props.session().absoluteLifetime());
        return id;
    }

    /** Read-only lookup (the gateway is the one that slides the idle timeout). */
    public Optional<Session> find(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        Map<Object, Object> e = redis.opsForHash().entries(SESSION_PREFIX + sha256(id));
        if (e.isEmpty()) return Optional.empty();
        long absolute = Long.parseLong((String) e.getOrDefault("absoluteExpiry", "0"));
        if (System.currentTimeMillis() > absolute) return Optional.empty();
        return Optional.of(new Session((String) e.get("userId"), (String) e.get("roles")));
    }

    public void delete(String id) {
        if (id == null || id.isBlank()) return;
        String hash = sha256(id);
        String key = SESSION_PREFIX + hash;
        Object userId = redis.opsForHash().get(key, "userId");
        redis.delete(key);
        if (userId != null) redis.opsForSet().remove(USER_SESSIONS_PREFIX + userId, hash);
    }

    /** Logs a user out everywhere (blocking, role change). */
    public void deleteAllForUser(String userId) {
        String setKey = USER_SESSIONS_PREFIX + userId;
        Set<String> hashes = redis.opsForSet().members(setKey);
        if (hashes != null) hashes.forEach(h -> redis.delete(SESSION_PREFIX + h));
        redis.delete(setKey);
    }

    static String sha256(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
