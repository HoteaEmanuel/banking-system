package com.example.auth_service.dto;

import com.example.auth_service.entity.Role;
import jakarta.validation.constraints.NotNull;

public record RoleChangeRequest(@NotNull Role role) {}
