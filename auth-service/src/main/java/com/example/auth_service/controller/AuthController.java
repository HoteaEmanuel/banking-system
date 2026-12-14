package com.example.auth_service.controller;

import com.example.auth_service.config.AuthProperties;
import com.example.auth_service.dto.*;
import com.example.auth_service.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private static final String SESSION_COOKIE = "${auth.cookie.name:SESSION}";

    private final AuthService authService;
    private final AuthProperties props;

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.of(authService.register(req)));
    }

    @PostMapping("/login")
    public ResponseEntity<UserResponse> login(@Valid @RequestBody LoginRequest req) {
        var result = authService.login(req);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(result.sessionId(), props.session().absoluteLifetime()).toString())
                .body(UserResponse.of(result.user()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId) {
        authService.logout(sessionId);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString())
                .build();
    }

    @GetMapping("/me")
    public UserResponse me(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId) {
        return UserResponse.of(authService.currentUser(sessionId));
    }

    // Admin endpoints check the session themselves as well, they do not rely only on the gateway having filtered the call.

    @PatchMapping("/admin/users/{userId}/block")
    public UserResponse block(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId, @PathVariable String userId) {
        authService.requireAdmin(sessionId);
        return UserResponse.of(authService.block(userId));
    }

    @PatchMapping("/admin/users/{userId}/unblock")
    public UserResponse unblock(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId, @PathVariable String userId) {
        authService.requireAdmin(sessionId);
        return UserResponse.of(authService.unblock(userId));
    }

    @PatchMapping("/admin/users/{userId}/role")
    public UserResponse changeRole(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId,
                                   @PathVariable String userId, @Valid @RequestBody RoleChangeRequest req) {
        authService.requireAdmin(sessionId);
        return UserResponse.of(authService.changeRole(userId, req.role()));
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(props.cookie().name(), value)
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
