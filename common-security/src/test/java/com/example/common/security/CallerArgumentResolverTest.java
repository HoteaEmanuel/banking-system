package com.example.common.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class CallerArgumentResolverTest {
    private final CallerArgumentResolver resolver = new CallerArgumentResolver();

    @SuppressWarnings("unused")
    void handler(Caller caller, String other) {}

    private MethodParameter param(int index) throws NoSuchMethodException {
        return new MethodParameter(getClass().getDeclaredMethod("handler", Caller.class, String.class), index);
    }

    private Object resolveFor(String userId, String... authorities) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(userId, null, AuthorityUtils.createAuthorityList(authorities)));
        return resolver.resolveArgument(param(0), null, new ServletWebRequest(new MockHttpServletRequest()), null);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void supportsOnlyCallerParameters() throws Exception {
        assertThat(resolver.supportsParameter(param(0))).isTrue();
        assertThat(resolver.supportsParameter(param(1))).isFalse();
    }

    @Test
    void customerIsNotAdmin() throws Exception {
        assertThat(resolveFor("u1", "ROLE_CUSTOMER")).isEqualTo(new Caller("u1", false));
    }

    @Test
    void adminRoleSetsAdminFlag() throws Exception {
        assertThat(resolveFor("u2", "ROLE_CUSTOMER", "ROLE_ADMIN")).isEqualTo(new Caller("u2", true));
    }

    @Test
    void roleNamedLikeAdminButWithoutPrefixIsNotAdmin() throws Exception {
        assertThat(((Caller) resolveFor("u3", "ADMIN")).admin()).isFalse();
    }
}
