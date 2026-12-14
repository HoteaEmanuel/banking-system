package com.example.transaction_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.entity.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TransactionResponse {
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String senderAccountNumber;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String receiverAccountNumber;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private BigDecimal amount;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private TransactionType type;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private TransactionStatus status;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
    private String description;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
    private String failureReason;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String referenceNumber;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime createdAt;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
    private LocalDateTime completedAt;
}
