package com.example.api_gateway.security;

import com.example.api_gateway.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Set;

/**
 * CSRF defense next to SameSite=Strict: a state-changing request that names a foreign Origin is refused.
 * Requests without an Origin header (curl, servers, same-origin GET) pass.
 */
@RequiredArgsConstructor
public class OriginCheckWebFilter implements WebFilter {
    private static final Set<HttpMethod> SAFE = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);
    private final AuthProperties props;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String origin = exchange.getRequest().getHeaders().getOrigin();
        if (!SAFE.contains(exchange.getRequest().getMethod()) && origin != null && !props.allowedOrigins().contains(origin)) {
            return JsonErrors.write(exchange, HttpStatus.FORBIDDEN, "Origin not allowed");
        }
        return chain.filter(exchange);
    }
}
