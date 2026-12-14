package com.example.auth_service.config;

import com.example.auth_service.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {
    private final AuthProperties props;
    private final AuthService authService;

    @Override
    public void run(ApplicationArguments args) {
        var a = props.bootstrapAdmin();
        if (a != null && a.email() != null && !a.email().isBlank() && a.password() != null && a.password().length() >= 10) {
            authService.createAdminIfMissing(a.email(), a.password());
        }
    }
}
