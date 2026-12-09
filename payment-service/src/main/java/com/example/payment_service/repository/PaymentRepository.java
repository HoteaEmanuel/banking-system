package com.example.payment_service.repository;

import com.example.payment_service.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    boolean existsByReferenceNumber(String referenceNumber);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payment> findByStripePaymentIntentId(String paymentIntentId);
}
