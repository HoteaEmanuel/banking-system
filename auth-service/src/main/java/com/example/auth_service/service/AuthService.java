package com.example.auth_service.service;

import com.example.auth_service.dto.LoginRequest;
import com.example.auth_service.dto.RegisterRequest;
import com.example.auth_service.entity.Role;
import com.example.auth_service.entity.User;
import com.example.auth_service.entity.UserStatus;
import com.example.auth_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SessionStore sessions;
    private final LoginThrottle throttle;

    /** Used so a login for an unknown email costs as much time as a real one (no user enumeration by timing). */
    private String dummyHash;

    public record LoginResult(User user, String sessionId) {}

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public User register(RegisterRequest req) {
        String email = normalize(req.email());
        if (users.existsByEmail(email)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        try {
            return users.save(User.builder()
                    .email(email)
                    .passwordHash(encoder.encode(req.password()))
                    .fullName(req.fullName().trim())
                    .role(Role.CUSTOMER) // public registration can never create an admin
                    .status(UserStatus.ACTIVE)
                    .build());
        } catch (DataIntegrityViolationException race) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
    }

    public LoginResult login(LoginRequest req) {
        String email = normalize(req.email());
        if (throttle.isLocked(email)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed attempts, try again later");
        }
        User user = users.findByEmail(email).orElse(null);
        boolean ok = encoder.matches(req.password(), user != null ? user.getPasswordHash() : dummy());
        if (user == null || !ok) {
            throttle.recordFailure(email);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        if (user.getStatus() == UserStatus.BLOCKED) {
            // Only said after the password was right, so it does not reveal which emails exist.
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account is blocked");
        }
        throttle.clear(email);
        return new LoginResult(user, sessions.create(user.getId(), user.getRole().name()));
    }

    public void logout(String sessionId) {
        sessions.delete(sessionId);
    }

    public User currentUser(String sessionId) {
        SessionStore.Session s = sessions.find(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated"));
        return users.findById(s.userId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated"));
    }

    public User requireAdmin(String sessionId) {
        User u = currentUser(sessionId);
        if (u.getRole() != Role.ADMIN || u.getStatus() != UserStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin only");
        return u;
    }

    public Page<User> listUsers(Pageable pageable) {
        return users.findAll(pageable);
    }

    public User block(String userId) {
        User u = find(userId);
        u.setStatus(UserStatus.BLOCKED);
        users.save(u);
        sessions.deleteAllForUser(userId); // takes effect on the user's very next request
        return u;
    }

    public User unblock(String userId) {
        User u = find(userId);
        u.setStatus(UserStatus.ACTIVE);
        return users.save(u);
    }

    public User changeRole(String userId, Role role) {
        User u = find(userId);
        u.setRole(role);
        users.save(u);
        sessions.deleteAllForUser(userId); // old sessions carry the old role, so the user logs in again
        return u;
    }

    /** Used by the bootstrap runner. */
    public void createAdminIfMissing(String email, String password) {
        String e = normalize(email);
        if (users.existsByEmail(e)) return;
        users.save(User.builder().email(e).passwordHash(encoder.encode(password)).fullName("Administrator")
                .role(Role.ADMIN).status(UserStatus.ACTIVE).build());
        log.info("Bootstrap admin created");
    }

    private User find(String userId) {
        return users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private synchronized String dummy() {
        if (dummyHash == null) dummyHash = encoder.encode("dummy-password-for-timing");
        return dummyHash;
    }
}
