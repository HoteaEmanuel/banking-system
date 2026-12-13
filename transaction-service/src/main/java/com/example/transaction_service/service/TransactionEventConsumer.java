package com.example.transaction_service.service;


import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.exception.TransactionNotFoundException;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionEventConsumer {
    private static final String TRANSACTION_OTP_GENERATED_TOPIC = "transaction.otp.generated";
    private static final Long OTP_EXPIRY_MINUTES = 3L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final TransactionRepository transactionRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final TransactionService transactionService;

    @KafkaListener(topics = "verification.required", groupId = "fraud-detection-group")
    @Transactional
    public void consumeVerificationRequiredEvent(@Payload Map<String, Object> payload) {

        try {
            String accountNumber = (String) payload.get("accountNumber");
            String transactionId = (String) payload.get("transactionId");
            BigDecimal amount = new BigDecimal(String.valueOf(payload.get("amount")));
            String reason = (String) payload.get("reason");

            Transaction transaction = transactionRepository.findById(transactionId)
                    .orElseThrow(() -> new TransactionNotFoundException(transactionId));

            if (transaction.getStatus() != TransactionStatus.PROCESSING) {
                log.warn("Transaction {} not PROCESSING - skipping", transactionId);
                return;
            }

            // Generate 6 digit OTP

            String otp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));

            // Store OTP in Redis - expires in 5 minutes
            String otpKey = "verification:otp" + transactionId;

            redisTemplate.opsForValue().set(otpKey, otp, OTP_EXPIRY_MINUTES, TimeUnit.MINUTES);

            transaction.setStatus(TransactionStatus.PENDING_VERIFICATION);

            log.info("OTP generated for transaction: {} expires in {}", transaction, OTP_EXPIRY_MINUTES);

            // Notify user, produce notify event that the Notification Service produces notification and notifies the user

            Map<String, Object> otpEvent = new HashMap<>();
            otpEvent.put("accountNumber", accountNumber);
            otpEvent.put("transactionId", transactionId);
            otpEvent.put("otp", otp);
            otpEvent.put("reason", reason);
            otpEvent.put("amount", amount);

            kafkaTemplate.send(TRANSACTION_OTP_GENERATED_TOPIC, transactionId, otpEvent);

            otpEvent.remove("otp");
            log.info("Transaction OTP Event was produced: {}", otpEvent);


        } catch (Exception e) {
            log.error("Error handling verification required event: {}", e.getMessage());
            throw new RuntimeException(e);
        }
    }

    @KafkaListener(topics = "transaction.credit.failed")
    public void consumeCreditFailed(@Payload Map<String, Object> payload) {
        try {
            transactionService.processCreditFailed((String) payload.get("transactionId"),
                    (String) payload.get("reason"));
        } catch (Exception e) {
            log.error("Error processing credit failure: {}", e.getMessage());
            throw new RuntimeException(e);
        }
    }

    @KafkaListener(topics = "fraud.check.clean")
    public void consumeFraudCheckClean(@Payload Map<String, Object> payload) {
        try {
            String transactionId = (String) payload.get("transactionId");
            transactionService.processCleanResult(transactionId);
        } catch (Exception e) {
            log.error("Error processing fraud check result clean {}",e.getMessage());
            throw new RuntimeException(e);
        }
    }


}
