package com.example.account_service.security;

/** The authenticated user behind a request, for the service layer's ownership checks. */
public record Caller(String userId, boolean admin) {
}
