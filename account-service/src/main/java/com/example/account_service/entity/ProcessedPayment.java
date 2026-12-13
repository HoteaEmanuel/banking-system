package com.example.account_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Records that a payment (top-up) has already been credited to an account, so a duplicate
 * payment.completed event (Stripe webhook retry, Kafka redelivery) never credits twice.
 * The primary key is the payment id.
 */
@Entity
@Table(name = "processed_payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProcessedPayment {
    @Id
    private String paymentId;

    @Column(nullable = false)
    private String accountNumber;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @CreationTimestamp
    private LocalDateTime processedAt;
}
