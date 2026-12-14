package com.example.auth_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(@NotBlank @Size(min = 1, max = 254) String email, @NotBlank @Size(min = 1, max = 72) String password) {}
