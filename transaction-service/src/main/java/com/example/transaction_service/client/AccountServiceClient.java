package com.example.transaction_service.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
@FeignClient(name="account-service", url="${account.service.url}")
@Component
public interface AccountServiceClient {

    /**
     * Ownership check: account-service answers 200 only if the account belongs to {@code userId}, 404 otherwise.
     * Only X-User-Id is sent (no roles), so an admin gets no special treatment when money moves.
     */
    @GetMapping("/api/v1/accounts/{accountNumber}")
    ResponseEntity<Void> checkOwnedBy(@PathVariable String accountNumber, @RequestHeader("X-User-Id") String userId);

    @PutMapping("/api/v1/accounts/{accountNumber}/deduct")
    String deductBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount);

    @PutMapping("/api/v1/accounts/{accountNumber}/credit")
    ResponseEntity<String> creditBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount);

    @PutMapping("/api/v1/accounts/{accountNumber}/refund")
    ResponseEntity<String> refundBalance(@PathVariable String accountNumber, @RequestParam BigDecimal amount);
}
