package com.example.transaction_service.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transactions")
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Transaction {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    /** The user who started the transfer (auth-service user id). Null on rows from before ownership existed: only admins see those. */
    private String userId;

    @Column(nullable = false)
    private String senderAccountNumber;
    @Column(nullable = false)
    private String receiverAccountNumber;
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status;

    private String description;
    private String failureReason;
    private String referenceNumber;
    @CreationTimestamp
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
