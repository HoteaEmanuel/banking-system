package com.example.account_service.exception;

/** No account exists with the given account number. Mapped to HTTP 404. */
public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException(String accountNumber) {
        super("Account not found: " + accountNumber);
    }
}
