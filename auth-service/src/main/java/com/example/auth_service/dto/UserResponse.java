package com.example.auth_service.dto;

import com.example.auth_service.entity.Role;
import com.example.auth_service.entity.User;
import com.example.auth_service.entity.UserStatus;

public record UserResponse(String id, String email, String fullName, Role role, UserStatus status) {
    public static UserResponse of(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus());
    }
}
