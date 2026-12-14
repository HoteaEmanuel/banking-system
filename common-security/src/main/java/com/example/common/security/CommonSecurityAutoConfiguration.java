package com.example.common.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/** Registered automatically in every service that has this module on its classpath. */
@AutoConfiguration
public class CommonSecurityAutoConfiguration {

    /** Controller methods can take a {@link Caller} parameter. */
    @Bean
    public WebMvcConfigurer callerArgumentResolverConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new CallerArgumentResolver());
            }
        };
    }

    /** Credentials are never checked in the services (the gateway did), so keep Spring Boot from generating a default user. */
    @Bean
    public AuthenticationManager noCredentialAuthenticationManager() {
        return authentication -> null;
    }
}
