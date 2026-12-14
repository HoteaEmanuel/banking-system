package com.example.account_service.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springdoc.core.annotations.ParameterObject;
import com.example.account_service.dto.AccountContactResponse;
import com.example.account_service.dto.AccountResponseDTO;
import com.example.account_service.dto.CreateAccountRequestDTO;
import com.example.common.security.Caller;
import com.example.account_service.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/accounts")
@Slf4j
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accountService;
    /** Every account in the system. Admin-only, enforced by SecurityConfig. */
    @GetMapping
    public ResponseEntity<PagedModel<AccountResponseDTO>> getAllAccounts(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) @ParameterObject Pageable pageable) {
        return ResponseEntity.ok(new PagedModel<>(this.accountService.getAllAccounts(pageable)));
    }

    /** The caller's own accounts. */
    @GetMapping("/mine")
    public ResponseEntity<PagedModel<AccountResponseDTO>> getMyAccounts(
            Caller caller,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) @ParameterObject Pageable pageable) {
        return ResponseEntity.ok(new PagedModel<>(this.accountService.getMyAccounts(caller, pageable)));
    }

    @GetMapping("/{accountNumber}")
    public ResponseEntity<AccountResponseDTO> getAccount(Caller caller, @PathVariable String accountNumber) {
        return ResponseEntity.ok(this.accountService.getAccount(caller, accountNumber));
    }

    /** The new account belongs to the caller (taken from the session, never from the request body). */
    @PostMapping
    public ResponseEntity<AccountResponseDTO> createAccount(
            Caller caller,
            @Valid @RequestBody CreateAccountRequestDTO accountRequestDTO
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(this.accountService.createAccount(caller.userId(), accountRequestDTO));
    }


    @GetMapping("/{accountNumber}/balance")
    public ResponseEntity<BigDecimal> getBalance(
            Caller caller,
            @PathVariable String accountNumber
    ) {
        return ResponseEntity.ok(this.accountService.getBalance(caller, accountNumber));
    }

    /**
     * Internal: balance without an owner check, called by fraud-service during the fraud check.
     * Denied by the gateway, open on the service port like deduct/credit/refund.
     */
    @Hidden   // service-to-service only, not part of the public API spec
    @GetMapping("/{accountNumber}/internal/balance")
    public ResponseEntity<BigDecimal> getBalanceInternal(@PathVariable String accountNumber) {
        return ResponseEntity.ok(this.accountService.getBalanceInternal(accountNumber));
    }

    /**
     * Internal: holder name and email, called by notification-service to address emails.
     * Denied by the gateway, open on the service port like the other internal endpoints.
     */
    @Hidden   // service-to-service only, not part of the public API spec
    @GetMapping("/{accountNumber}/internal/contact")
    public ResponseEntity<AccountContactResponse> getContactInternal(@PathVariable String accountNumber) {
        return ResponseEntity.ok(this.accountService.getContactInternal(accountNumber));
    }

    /** Admin-only (SecurityConfig). Fraud-service blocks accounts through Kafka, not through this endpoint. */
    @PatchMapping("/{accountNumber}/block")
    public ResponseEntity<String> blockAccount(@PathVariable String accountNumber) {
        this.accountService.blockAccount(accountNumber);
        return ResponseEntity.ok("Account blocked successfully!");
    }

    /**
     * Deduct Balance
     * Called by transaction service when transfer is initiated
     */
    @Hidden   // service-to-service only, not part of the public API spec
    @PutMapping("/{accountNumber}/deduct")
    public ResponseEntity<String> deductBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount) {
        this.accountService.deductBalance(accountNumber, amount);
        return ResponseEntity.ok("Balance deducted successfully!");
    }


    /**
     * Compensating transaction endpoint
     * Called by transaction service in 2 scenarios:
     * 1. Fraud detected -> refund sender
     * 2. Transaction completed -> Credit the receiver
     */
    @Hidden   // service-to-service only, not part of the public API spec
    @PutMapping("/{accountNumber}/credit")
    public ResponseEntity<String> creditBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount) {
        accountService.creditBalance(accountNumber, amount);
        return ResponseEntity.ok("Balance credited successfully");
    }

    /**
     * Refund endpoint - called by transaction service when a transfer is cancelled/failed.
     * Works on ACTIVE and BLOCKED accounts, fails for CLOSED ones.
     */
    @Hidden   // service-to-service only, not part of the public API spec
    @PutMapping("/{accountNumber}/refund")
    public ResponseEntity<String> refundBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount) {
        accountService.refundBalance(accountNumber, amount);
        return ResponseEntity.ok("Balance refunded successfully");
    }


}
