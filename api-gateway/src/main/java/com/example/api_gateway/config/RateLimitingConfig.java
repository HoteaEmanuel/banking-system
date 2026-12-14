package com.example.api_gateway.config;

import com.example.api_gateway.security.IdentityHeadersFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class RateLimitingConfig {

    /**
     * Keyed by user id once the session filter has authenticated the request (it runs first),
     * and by client IP for the unauthenticated ones (login, register).
     */
    @Bean
    public KeyResolver keyResolver() {
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst(IdentityHeadersFilter.USER_HEADER);
            if (userId != null) return Mono.just("user:" + userId);
            var remoteAddress = exchange.getRequest().getRemoteAddress();
            return Mono.just("ip:" + (remoteAddress != null ? remoteAddress.getAddress().getHostAddress() : "unknown"));
        };
    }
}
