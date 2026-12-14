package com.example.auth_service.service;

import com.example.auth_service.dto.LoginRequest;
import com.example.auth_service.dto.RegisterRequest;
import com.example.auth_service.entity.Role;
import com.example.auth_service.entity.User;
import com.example.auth_service.entity.UserStatus;
import com.example.auth_service.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock UserRepository users;
    @Mock PasswordEncoder encoder;
    @Mock SessionStore sessions;
    @Mock LoginThrottle throttle;
    AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, encoder, sessions, throttle);
    }

    private static User user(String id, Role role, UserStatus status) {
        return User.builder().id(id).email("alice@example.com").passwordHash("HASH").fullName("Alice").role(role).status(status).build();
    }

    private static void assertStatus(Throwable t, HttpStatus expected) {
        assertThat(t).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) t).getStatusCode().value()).isEqualTo(expected.value());
    }

    @Nested
    class Register {
        @Test
        void createsAnActiveCustomerWithAHashedPasswordAndANormalisedEmail() {
            when(users.existsByEmail("alice@example.com")).thenReturn(false);
            when(encoder.encode("Customer-Pass-1")).thenReturn("HASH");
            when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            service.register(new RegisterRequest("  Alice@Example.COM ", "Customer-Pass-1", " Alice Smith "));

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(users).save(saved.capture());
            User u = saved.getValue();
            assertThat(u.getEmail()).isEqualTo("alice@example.com");
            assertThat(u.getPasswordHash()).isEqualTo("HASH").isNotEqualTo("Customer-Pass-1");
            assertThat(u.getFullName()).isEqualTo("Alice Smith");
            assertThat(u.getRole()).as("public registration must never create an admin").isEqualTo(Role.CUSTOMER);
            assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        void takenEmailIsAConflict() {
            when(users.existsByEmail("alice@example.com")).thenReturn(true);

            assertThatThrownBy(() -> service.register(new RegisterRequest("alice@example.com", "Customer-Pass-1", "Alice")))
                    .satisfies(e -> assertStatus(e, HttpStatus.CONFLICT));
            verify(users, never()).save(any());
        }

        @Test
        void aRaceOnTheUniqueIndexIsAlsoAConflictNotAServerError() {
            when(users.existsByEmail(any())).thenReturn(false);
            when(encoder.encode(any())).thenReturn("HASH");
            when(users.save(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

            assertThatThrownBy(() -> service.register(new RegisterRequest("alice@example.com", "Customer-Pass-1", "Alice")))
                    .satisfies(e -> assertStatus(e, HttpStatus.CONFLICT));
        }
    }

    @Nested
    class Login {
        @Test
        void correctCredentialsCreateASessionWithTheUsersRoleAndResetTheFailureCounter() {
            User alice = user("u1", Role.CUSTOMER, UserStatus.ACTIVE);
            when(throttle.isLocked("alice@example.com")).thenReturn(false);
            when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
            when(encoder.matches("pw", "HASH")).thenReturn(true);
            when(sessions.create("u1", "CUSTOMER")).thenReturn("session-id");

            AuthService.LoginResult result = service.login(new LoginRequest("  ALICE@example.com", "pw"));

            assertThat(result.sessionId()).isEqualTo("session-id");
            assertThat(result.user()).isSameAs(alice);
            verify(throttle).clear("alice@example.com");
        }

        @Test
        void adminSessionCarriesTheAdminRole() {
            when(throttle.isLocked(any())).thenReturn(false);
            when(users.findByEmail(any())).thenReturn(Optional.of(user("a1", Role.ADMIN, UserStatus.ACTIVE)));
            when(encoder.matches(any(), eq("HASH"))).thenReturn(true);
            when(sessions.create("a1", "ADMIN")).thenReturn("s");

            assertThat(service.login(new LoginRequest("alice@example.com", "pw")).sessionId()).isEqualTo("s");
        }

        @Test
        void wrongPasswordIsUnauthorizedAndCountsAsAFailure() {
            when(throttle.isLocked(any())).thenReturn(false);
            when(users.findByEmail(any())).thenReturn(Optional.of(user("u1", Role.CUSTOMER, UserStatus.ACTIVE)));
            when(encoder.matches("bad", "HASH")).thenReturn(false);

            assertThatThrownBy(() -> service.login(new LoginRequest("alice@example.com", "bad")))
                    .satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
            verify(throttle).recordFailure("alice@example.com");
            verify(sessions, never()).create(any(), any());
        }

        @Test
        void unknownEmailGivesTheSameAnswerAsAWrongPasswordAndStillHashesToCostTheSameTime() {
            when(throttle.isLocked(any())).thenReturn(false);
            when(users.findByEmail(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.login(new LoginRequest("nobody@example.com", "pw")))
                    .satisfies(e -> {
                        assertStatus(e, HttpStatus.UNAUTHORIZED);
                        assertThat(((ResponseStatusException) e).getReason()).isEqualTo("Invalid email or password");
                    });
            verify(encoder).matches(eq("pw"), any());
            verify(throttle).recordFailure("nobody@example.com");
        }

        @Test
        void lockedAccountIsRefusedEvenBeforeThePasswordIsChecked() {
            when(throttle.isLocked("alice@example.com")).thenReturn(true);

            assertThatThrownBy(() -> service.login(new LoginRequest("alice@example.com", "right-password")))
                    .satisfies(e -> assertStatus(e, HttpStatus.TOO_MANY_REQUESTS));
            verify(users, never()).findByEmail(any());
            verify(encoder, never()).matches(any(), any());
        }

        @Test
        void blockedUserWithTheRightPasswordIsForbiddenAndGetsNoSession() {
            when(throttle.isLocked(any())).thenReturn(false);
            when(users.findByEmail(any())).thenReturn(Optional.of(user("u1", Role.CUSTOMER, UserStatus.BLOCKED)));
            when(encoder.matches("pw", "HASH")).thenReturn(true);

            assertThatThrownBy(() -> service.login(new LoginRequest("alice@example.com", "pw")))
                    .satisfies(e -> assertStatus(e, HttpStatus.FORBIDDEN));
            verify(sessions, never()).create(any(), any());
        }

        @Test
        void blockedUserWithAWrongPasswordLearnsNothingAboutTheBlock() {
            when(throttle.isLocked(any())).thenReturn(false);
            when(users.findByEmail(any())).thenReturn(Optional.of(user("u1", Role.CUSTOMER, UserStatus.BLOCKED)));
            when(encoder.matches("bad", "HASH")).thenReturn(false);

            assertThatThrownBy(() -> service.login(new LoginRequest("alice@example.com", "bad")))
                    .satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        }
    }

    @Nested
    class CurrentUser {
        @Test
        void noSessionIsUnauthorized() {
            when(sessions.find("nope")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.currentUser("nope")).satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        }

        @Test
        void sessionOfADeletedUserIsUnauthorized() {
            when(sessions.find("s")).thenReturn(Optional.of(new SessionStore.Session("gone", "CUSTOMER")));
            when(users.findById("gone")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.currentUser("s")).satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        }

        @Test
        void validSessionReturnsTheUser() {
            User alice = user("u1", Role.CUSTOMER, UserStatus.ACTIVE);
            when(sessions.find("s")).thenReturn(Optional.of(new SessionStore.Session("u1", "CUSTOMER")));
            when(users.findById("u1")).thenReturn(Optional.of(alice));

            assertThat(service.currentUser("s")).isSameAs(alice);
        }
    }

    @Nested
    class AdminOnly {
        private void sessionFor(User u) {
            when(sessions.find("s")).thenReturn(Optional.of(new SessionStore.Session(u.getId(), u.getRole().name())));
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
        }

        @Test
        void customerIsForbidden() {
            sessionFor(user("u1", Role.CUSTOMER, UserStatus.ACTIVE));

            assertThatThrownBy(() -> service.requireAdmin("s")).satisfies(e -> assertStatus(e, HttpStatus.FORBIDDEN));
        }

        @Test
        void blockedAdminIsForbidden() {
            sessionFor(user("a1", Role.ADMIN, UserStatus.BLOCKED));

            assertThatThrownBy(() -> service.requireAdmin("s")).satisfies(e -> assertStatus(e, HttpStatus.FORBIDDEN));
        }

        @Test
        void activeAdminPasses() {
            User admin = user("a1", Role.ADMIN, UserStatus.ACTIVE);
            sessionFor(admin);

            assertThat(service.requireAdmin("s")).isSameAs(admin);
        }

        @Test
        void missingSessionIsUnauthorizedNotForbidden() {
            when(sessions.find(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.requireAdmin(null)).satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        }
    }

    @Nested
    class Administration {
        @Test
        void blockingMarksTheUserBlockedAndKillsAllTheirSessions() {
            User u = user("u1", Role.CUSTOMER, UserStatus.ACTIVE);
            when(users.findById("u1")).thenReturn(Optional.of(u));

            service.block("u1");

            assertThat(u.getStatus()).isEqualTo(UserStatus.BLOCKED);
            verify(users).save(u);
            verify(sessions).deleteAllForUser("u1");
        }

        @Test
        void unblockingRestoresTheUserWithoutTouchingSessions() {
            User u = user("u1", Role.CUSTOMER, UserStatus.BLOCKED);
            when(users.findById("u1")).thenReturn(Optional.of(u));
            when(users.save(u)).thenReturn(u);

            service.unblock("u1");

            assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
            verify(sessions, never()).deleteAllForUser(any());
        }

        @Test
        void changingTheRoleLogsTheUserOutEverywhereBecauseOldSessionsCarryTheOldRole() {
            User u = user("u1", Role.CUSTOMER, UserStatus.ACTIVE);
            when(users.findById("u1")).thenReturn(Optional.of(u));

            service.changeRole("u1", Role.ADMIN);

            assertThat(u.getRole()).isEqualTo(Role.ADMIN);
            verify(sessions).deleteAllForUser("u1");
        }

        @Test
        void unknownUserIsNotFound() {
            when(users.findById("ghost")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.block("ghost")).satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND));
            verify(sessions, never()).deleteAllForUser(any());
        }

        @Test
        void bootstrapAdminIsCreatedOnlyWhenMissing() {
            when(users.existsByEmail("admin@example.com")).thenReturn(false);
            when(encoder.encode("Admin-Pass-1234")).thenReturn("HASH");

            service.createAdminIfMissing(" Admin@Example.com ", "Admin-Pass-1234");

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(users).save(saved.capture());
            assertThat(saved.getValue().getRole()).isEqualTo(Role.ADMIN);
            assertThat(saved.getValue().getEmail()).isEqualTo("admin@example.com");
        }

        @Test
        void existingBootstrapAdminIsLeftAlone() {
            when(users.existsByEmail("admin@example.com")).thenReturn(true);

            service.createAdminIfMissing("admin@example.com", "Admin-Pass-1234");

            verify(users, never()).save(any());
        }
    }

    @Test
    void logoutDeletesTheSession() {
        service.logout("s");

        verify(sessions).delete("s");
    }

    @Test
    void listUsersReturnsTheRepositoryPage() {
        var pageable = org.springframework.data.domain.PageRequest.of(0, 20);
        var page = new org.springframework.data.domain.PageImpl<>(java.util.List.of(user("u1", Role.CUSTOMER, UserStatus.ACTIVE)), pageable, 1);
        when(users.findAll(pageable)).thenReturn(page);

        assertThat(service.listUsers(pageable).getContent()).extracting(User::getId).containsExactly("u1");
    }
}
