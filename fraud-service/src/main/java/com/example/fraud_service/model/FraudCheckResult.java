package com.example.fraud_service.model;

import lombok.*;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class FraudCheckResult {
    private boolean fraud;
    private String reason;
}
