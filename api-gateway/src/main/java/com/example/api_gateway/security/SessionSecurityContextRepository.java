package com.example.api_gateway.security;

import com.example.api_gateway.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.server.context.ServerSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Turns the SESSION cookie into the authenticated user. Redis layout is owned by auth-service's SessionStore:
 *   session:{sha256(id)} -> hash {userId, roles, absoluteExpiry(epoch ms)}, TTL = idle timeout
 * No cookie, unknown id or expired session -> empty context (the request is anonymous and the path rules decide).
 * Each lookup slides the idle timeout, never past the absolute lifetime.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class SessionSecurityContextRepository implements ServerSecurityContextRepository {
    private static final String SESSION_PREFIX = "session:";

    private final ReactiveStringRedisTemplate redis;
    private final AuthProperties props;

    @Override
    public Mono<Void> save(ServerWebExchange exchange, SecurityContext context) {
        return Mono.empty(); // sessions are created by auth-service only
    }

    @Override
    public Mono<SecurityContext> load(ServerWebExchange exchange) {
        HttpCookie cookie = exchange.getRequest().getCookies().getFirst(props.cookie().name());
        if (cookie == null || cookie.getValue().isBlank()) return Mono.empty();

        String key = SESSION_PREFIX + sha256(cookie.getValue());
        return redis.<String, String>opsForHash().entries(key)
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .flatMap(session -> {
                    String userId = session.get("userId");
                    long remaining = parseLong(session.get("absoluteExpiry")) - System.currentTimeMillis();
                    if (session.isEmpty()) return Mono.<SecurityContext>empty();
                    if (userId == null || remaining <= 0) return redis.delete(key).then(Mono.<SecurityContext>empty());

                    Duration idle = props.session().idleTimeout();
                    Duration left = Duration.ofMillis(remaining);
                    List<GrantedAuthority> authorities = Arrays.stream(session.getOrDefault("roles", "").split(","))
                            .map(String::trim).filter(r -> !r.isEmpty())
                            .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r.toUpperCase()))
                            .toList();
                    SecurityContext context = new SecurityContextImpl(
                            UsernamePasswordAuthenticationToken.authenticated(userId, null, authorities));
                    return redis.expire(key, left.compareTo(idle) < 0 ? left : idle).thenReturn(context);
                })
                // Fail closed: if Redis cannot be reached nobody gets in.
                .onErrorMap(e -> !(e instanceof ResponseStatusException), e -> {
                    log.error("Session lookup failed, denying request", e);
                    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Authentication unavailable");
                });
    }

    private static long parseLong(String v) {
        try {
            return v == null ? 0 : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String sha256(String value) {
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
