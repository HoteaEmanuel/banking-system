package com.example.account_service.exception;

/** An account already exists for the given email. Mapped to HTTP 409. */
public class AccountAlreadyExistsException extends RuntimeException {
    public AccountAlreadyExistsException() {
        super("An account already exists for this email");
    }
}
