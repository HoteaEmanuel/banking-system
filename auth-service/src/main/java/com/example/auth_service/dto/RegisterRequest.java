package com.example.auth_service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(min = 1, max = 254) String email,
        // 72 = BCrypt's input limit
        @NotBlank @Size(min = 10, max = 72, message = "must be 10-72 characters") String password,
        @NotBlank @Size(min = 2, max = 100) String fullName) {}
