package com.example.common.security;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayIdentityFilterTest {
    private final GatewayIdentityFilter filter = new GatewayIdentityFilter();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** Runs the filter and returns the authentication that was visible to the rest of the chain. */
    private Authentication run(String userId, String roles) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userId != null) request.addHeader("X-User-Id", userId);
        if (roles != null) request.addHeader("X-Roles", roles);
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).as("the chain must always continue").isNotNull();
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void withoutUserIdHeaderTheRequestStaysAnonymous() throws Exception {
        assertThat(run(null, null)).isNull();
    }

    @Test
    void rolesAloneDoNotAuthenticate() throws Exception {
        assertThat(run(null, "ADMIN")).isNull();
    }

    @Test
    void blankUserIdIsIgnored() throws Exception {
        assertThat(run("   ", "ADMIN")).isNull();
    }

    @Test
    void userIdAndRoleBecomeAnAuthenticatedUserWithRolePrefix() throws Exception {
        Authentication auth = run("user-1", "CUSTOMER");

        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getName()).isEqualTo("user-1");
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void userIdIsTrimmed() throws Exception {
        assertThat(run("  user-1 ", "CUSTOMER").getName()).isEqualTo("user-1");
    }

    @Test
    void severalRolesAreSplitTrimmedAndUpperCased() throws Exception {
        Authentication auth = run("user-1", "customer, admin ,");

        assertThat(auth.getAuthorities()).extracting("authority").containsExactlyInAnyOrder("ROLE_CUSTOMER", "ROLE_ADMIN");
    }

    @Test
    void userWithoutRolesHeaderIsAuthenticatedWithNoAuthorities() throws Exception {
        Authentication auth = run("user-1", null);

        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getAuthorities()).isEmpty();
    }
}
