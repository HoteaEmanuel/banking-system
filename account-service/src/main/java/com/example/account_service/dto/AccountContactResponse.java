package com.example.account_service.dto;

/** Who to notify about an account. Internal (service-to-service) only. */
public record AccountContactResponse(String holderName, String email) {
}
