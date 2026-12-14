package com.example.account_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Turns the identity the api-gateway puts on the request (X-User-Id / X-Roles) into the authenticated user.
 * Calls without X-User-Id (e.g. transaction-service's internal calls) stay anonymous and the path rules decide.
 * NOTE: only trustworthy for traffic that came through the gateway, which strips client copies of these headers.
 * A service reached directly on its own port can still be called with forged headers.
 */
public class GatewayIdentityFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String userId = request.getHeader("X-User-Id");
        if (userId != null && !userId.isBlank()) {
            String roles = request.getHeader("X-Roles");
            List<GrantedAuthority> authorities = roles == null ? List.of() : Arrays.stream(roles.split(","))
                    .map(String::trim).filter(r -> !r.isEmpty())
                    .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r.toUpperCase()))
                    .toList();
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(userId.trim(), null, authorities));
        }
        chain.doFilter(request, response);
    }
}
