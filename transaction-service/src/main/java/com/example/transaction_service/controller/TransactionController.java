package com.example.transaction_service.controller;

import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.dto.TransferRequestDTO;
import com.example.transaction_service.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Slf4j
public class TransactionController {
    private final TransactionService transactionService;


    @GetMapping

    @PostMapping
    public ResponseEntity<TransactionResponse> transfer(@Valid @RequestBody TransferRequestDTO requestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(this.transactionService.transfer(requestDTO));
    }

    @GetMapping("/{transactionId}")
    public ResponseEntity<TransactionResponse> getTransaction(@PathVariable String transactionId) {
        return ResponseEntity.ok(this.transactionService.getTransaction(transactionId));
    }

    @GetMapping("/account/{accountNumber}")
    public ResponseEntity<List<TransactionResponse>> getTransactionHistory(
            @PathVariable String accountNumber
    ) {
        return ResponseEntity.ok(this.transactionService.getTransactionHistory(accountNumber));
    }

    @PostMapping("/{transactionId}/verify-otp")
    public ResponseEntity<TransactionResponse> verifyOTP(@PathVariable String transactionId, @RequestParam String otp) {
        log.info("OTP verification request - transactionId: {}", transactionId);
        return ResponseEntity.ok(this.transactionService.verifyOTP(transactionId, otp));
    }


}
