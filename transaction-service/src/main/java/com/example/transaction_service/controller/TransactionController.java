package com.example.transaction_service.controller;

import com.example.common.security.Caller;
import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.dto.TransferRequestDTO;
import com.example.transaction_service.dto.VerifyOtpRequest;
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


    @PostMapping
    public ResponseEntity<TransactionResponse> transfer(Caller caller, @Valid @RequestBody TransferRequestDTO requestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(this.transactionService.transfer(caller, requestDTO));
    }

    @GetMapping("/{transactionId}")
    public ResponseEntity<TransactionResponse> getTransaction(Caller caller, @PathVariable String transactionId) {
        return ResponseEntity.ok(this.transactionService.getTransaction(caller, transactionId));
    }

    @GetMapping("/account/{accountNumber}")
    public ResponseEntity<List<TransactionResponse>> getTransactionHistory(
            Caller caller,
            @PathVariable String accountNumber
    ) {
        return ResponseEntity.ok(this.transactionService.getTransactionHistory(caller, accountNumber));
    }

    @PostMapping("/{transactionId}/verify-otp")
    public ResponseEntity<TransactionResponse> verifyOTP(Caller caller, @PathVariable String transactionId,
                                                         @Valid @RequestBody VerifyOtpRequest request) {
        log.info("OTP verification request - transactionId: {}", transactionId);
        return ResponseEntity.ok(this.transactionService.verifyOTP(caller, transactionId, request.otp()));
    }


}
