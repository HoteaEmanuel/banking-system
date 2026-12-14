package com.example.api_gateway.filter;

import com.example.api_gateway.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks the session cookie against Redis on every /api request and passes the user on as X-User-Id / X-Roles.
 * Redis layout is owned by auth-service's SessionStore: session:{sha256(id)} -> {userId, roles, absoluteExpiry}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class SessionAuthFilter implements GlobalFilter, Ordered {
    public static final String USER_HEADER = "X-User-Id";
    public static final String ROLES_HEADER = "X-Roles";
    private static final String SESSION_PREFIX = "session:";
    private static final Set<String> INTERNAL_ACTIONS = Set.of("deduct", "credit", "refund");
    private static final Set<HttpMethod> SAFE = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);

    private final ReactiveStringRedisTemplate redis;
    private final AuthProperties props;

    /** Runs before the route filters (rate limiter), so the limiter can key on the user id. */
    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        // Never trust identity headers coming from outside.
        var clean = exchange.mutate().request(r -> r.headers(h -> {
            h.remove(USER_HEADER);
            h.remove(ROLES_HEADER);
        })).build();

        List<String> seg = segments(request.getURI().getPath());
        if (seg == null) return reject(clean, HttpStatus.BAD_REQUEST, "Invalid path");
        if (seg.size() < 2 || !seg.get(0).equals("api")) return chain.filter(clean); // not an API route

        HttpMethod method = request.getMethod();

        // Internal service-to-service endpoints are never reachable through the gateway.
        if (isInternal(seg)) return reject(clean, HttpStatus.NOT_FOUND, "Not found");

        // Browser CSRF defence next to SameSite=Strict: a request that names a foreign Origin is refused.
        if (!SAFE.contains(method)) {
            String origin = request.getHeaders().getOrigin();
            if (origin != null && !props.allowedOrigins().contains(origin)) {
                return reject(clean, HttpStatus.FORBIDDEN, "Origin not allowed");
            }
        }

        if (isPublic(seg, method)) return chain.filter(clean);

        HttpCookie cookie = request.getCookies().getFirst(props.cookie().name());
        if (cookie == null || cookie.getValue().isBlank()) return reject(clean, HttpStatus.UNAUTHORIZED, "Not authenticated");

        String key = SESSION_PREFIX + sha256(cookie.getValue());
        return redis.<String, String>opsForHash().entries(key)
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .flatMap(session -> {
                    if (session.isEmpty()) return reject(clean, HttpStatus.UNAUTHORIZED, "Not authenticated");
                    long remaining = parseLong(session.get("absoluteExpiry")) - System.currentTimeMillis();
                    String userId = session.get("userId");
                    String roles = session.getOrDefault("roles", "");
                    if (remaining <= 0 || userId == null) {
                        return redis.delete(key).then(reject(clean, HttpStatus.UNAUTHORIZED, "Session expired"));
                    }
                    if (isAdminOnly(seg, method) && !hasRole(roles, "ADMIN")) {
                        return reject(clean, HttpStatus.FORBIDDEN, "Admin only");
                    }
                    // Slide the idle timeout, but never past the absolute lifetime.
                    Duration ttl = props.session().idleTimeout();
                    Duration left = Duration.ofMillis(remaining);
                    Duration newTtl = left.compareTo(ttl) < 0 ? left : ttl;
                    var authed = clean.mutate().request(r -> r.headers(h -> {
                        h.set(USER_HEADER, userId);
                        h.set(ROLES_HEADER, roles);
                    })).build();
                    return redis.expire(key, newTtl).then(chain.filter(authed));
                })
                .onErrorResume(e -> {
                    if (e instanceof org.springframework.web.server.ResponseStatusException) return Mono.error(e);
                    log.error("Session check failed, denying request", e);
                    return reject(clean, HttpStatus.SERVICE_UNAVAILABLE, "Authentication unavailable");
                });
    }

    private static boolean isPublic(List<String> seg, HttpMethod method) {
        if (HttpMethod.POST.equals(method) && seg.equals(List.of("api", "v1", "auth", "register"))) return true;
        if (HttpMethod.POST.equals(method) && seg.equals(List.of("api", "v1", "auth", "login"))) return true;
        // Stripe calls this one; it is protected by the Stripe signature, not a session.
        return HttpMethod.POST.equals(method) && seg.equals(List.of("api", "v1", "payments", "webhook"));
    }

    private static boolean isInternal(List<String> seg) {
        if (seg.size() < 5 || !seg.subList(0, 3).equals(List.of("api", "v1", "accounts"))) return false;
        return seg.subList(4, seg.size()).stream().anyMatch(INTERNAL_ACTIONS::contains);
    }

    private static boolean isAdminOnly(List<String> seg, HttpMethod method) {
        if (seg.equals(List.of("api", "v1", "accounts"))) return true; // list of ALL accounts
        if (seg.size() >= 4 && seg.subList(0, 4).equals(List.of("api", "v1", "auth", "admin"))) return true;
        return seg.size() == 5 && seg.subList(0, 3).equals(List.of("api", "v1", "accounts")) && seg.get(4).equals("block");
    }

    private static boolean hasRole(String roles, String role) {
        for (String r : roles.split(",")) if (r.trim().equalsIgnoreCase(role)) return true;
        return false;
    }

    /**
     * Decoded, lower-cased path segments with ";params" removed, so %64educt, //deduct or /deduct;x cannot slip past the
     * checks above while the downstream service still routes them. Returns null for . / .. segments.
     */
    static List<String> segments(String decodedPath) {
        List<String> out = new ArrayList<>();
        for (String s : decodedPath.split("/")) {
            int semi = s.indexOf(';');
            if (semi >= 0) s = s.substring(0, semi);
            if (s.isEmpty()) continue;
            if (s.equals(".") || s.equals("..")) return null;
            out.add(s.toLowerCase());
        }
        return out;
    }

    private static long parseLong(String v) {
        try {
            return v == null ? 0 : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String message) {
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body = ("{\"status\":" + status.value() + ",\"error\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
    }

    private static String sha256(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
