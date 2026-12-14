package com.example.fraud_service.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;

@FeignClient(name = "account-service", url = "${account.service.url}")
@Component
public interface AccountServiceClient {

    @GetMapping("/api/v1/accounts/{accountNumber}/internal/balance")
    BigDecimal getBalance(
            @PathVariable String accountNumber
    );
}
