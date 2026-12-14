package com.example.payment_service.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;


    // unique = index, so the row lock above locks just this row instead of scanning the table
    @Column(unique = true)
    private String stripePaymentIntentId;

    @Column(unique = true)
    private String referenceNumber;

    /** The user who started the payment (auth-service user id). Null on rows from before ownership existed. */
    private String userId;

    @Column(nullable = false)
    private String accountNumber;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    private String currency;
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus;

    private String description;
    private String failureReason;
    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;


}
