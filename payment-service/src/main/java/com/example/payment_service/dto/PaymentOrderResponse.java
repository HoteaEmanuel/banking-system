package com.example.payment_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PaymentOrderResponse {

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String paymentId;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String referenceNumber;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String clientSecret;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private BigDecimal amount;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String currency;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String status;

}
