package com.example.api_gateway.security;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Last step before proxying: drops any X-User-Id / X-Roles the client sent and, for an authenticated user,
 * sets them from the session. Runs before the route filters so the rate limiter can key on the user id.
 */
@Component
public class IdentityHeadersFilter implements GlobalFilter, Ordered {
    public static final String USER_HEADER = "X-User-Id";
    public static final String ROLES_HEADER = "X-Roles";

    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(a -> a != null && a.isAuthenticated())
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(auth -> {
                    var mutated = exchange.mutate().request(r -> r.headers(h -> {
                        h.remove(USER_HEADER);
                        h.remove(ROLES_HEADER);
                        auth.ifPresent(a -> {
                            h.set(USER_HEADER, a.getName());
                            h.set(ROLES_HEADER, roles(a));
                        });
                    })).build();
                    return chain.filter(mutated);
                });
    }

    private static String roles(Authentication a) {
        return a.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r).collect(Collectors.joining(","));
    }
}
