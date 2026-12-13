package com.example.fraud_service.service;

import com.example.fraud_service.client.AccountServiceClient;
import com.example.fraud_service.model.FraudCheckResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class FraudDetectionService {
    private static final String VERIFICATION_REQUIRED_EVENT_TOPIC = "verification.required";
    private static final String FRAUD_CHECK_CLEAN_TOPIC = "fraud.check.clean";
    private final AccountServiceClient accountServiceClient;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final RedisTemplate<String, Object> redisTemplate;
    @Value("${fraud.max-transactions-per-minute}")
    private int maxTransactionsPerMinute;
    @Value("${fraud.suspicious-amount-multiplier}")
    private double suspiciousAmountMultiplier;
    @Value("${fraud.max-balance-percentage}")
    private double maxBalancePercentage;

    @Value("${fraud.min-amount-for-balance-rule}")
    private double minAmountForBalanceRule;

    public void checkTransaction(Map<String, Object> payload) {
        String transactionId = payload.get("transactionId").toString();
        String accountNumber = payload.get("senderAccountNumber").toString();
        BigDecimal amount = new BigDecimal(String.valueOf(payload.get("amount")));

        // We need the balance so use the account service to fetch it

        BigDecimal balance = accountServiceClient.getBalance(accountNumber);

        log.info("Checking transaction: {} account: {} amount: {} balance: {}", transactionId, accountNumber,
                amount, balance);

        FraudCheckResult fraudResult = checkFraud(accountNumber, balance, amount);

        if (fraudResult.isFraud()) {
            log.info("Suspicious activity detected - account: {}, reason : {} - requesting OTP verification",
                    accountNumber, fraudResult.getReason());

            Map<String, Object> verificationEvent = new HashMap<>();
            verificationEvent.put("accountNumber", accountNumber);
            verificationEvent.put("transactionId", transactionId);
            verificationEvent.put("amount", amount);
            verificationEvent.put("reason", fraudResult.getReason());
            kafkaTemplate.send(VERIFICATION_REQUIRED_EVENT_TOPIC, transactionId, verificationEvent);
            return;
        }

        log.info("TRANSACTION CLEAN: {}", transactionId);
        Map<String, Object> transactionCleanEvent = new HashMap<>();
        transactionCleanEvent.put("transactionId", transactionId);
        transactionCleanEvent.put("isFraud", false);
        transactionCleanEvent.put("reason", null);

        kafkaTemplate.send(FRAUD_CHECK_CLEAN_TOPIC, transactionId, transactionCleanEvent);

    }

    private FraudCheckResult checkFraud(String accountNumber, BigDecimal balance, BigDecimal amount) {
        // Velocity check -> we check if the number of transactions in a minute exceeds a threshold

        if (isVelocityExceeded(accountNumber)) {
            return new FraudCheckResult(true, "Too many transactions in 60s" + " - Velocity limit exceeded");
        }

        // Amount check -> marks the transaction as suspicious if the amount is n times greater than the average
        if (isAmountSuspicious(accountNumber, amount)) {
            return new FraudCheckResult(true, "Unusual transaction amount" + " - Exceeds 3X your average");
        }

        // Balance check -> check if total amount exceeds a big percentage of the user balance

        if (balance.compareTo(BigDecimal.ZERO)>0 && isBalanceCheckFailed(balance, amount)) {
            return new FraudCheckResult(true, "Transaction exceeds " + 90 + "% of account balance");
        }

        return new FraudCheckResult(false, null);
    }


    private boolean isVelocityExceeded(String accountNumber) {
        String key = "fraud:velocity" + accountNumber;
        Long count = redisTemplate.opsForValue().increment(key);

        if (count != null && count == 1) {
            redisTemplate.expire(key, 60, TimeUnit.SECONDS);
        }

        log.info("Velocity check: account {} count: {}/{}", accountNumber, count, maxTransactionsPerMinute);

        return count != null && count > maxTransactionsPerMinute;
    }

    private boolean isAmountSuspicious(String accountNumber, BigDecimal amount) {
        String avgKey = "fraud.avg_amount" + accountNumber;
        Object stored = redisTemplate.opsForValue().get(avgKey);

        // First transaction of this account: nothing to compare against yet, start the average
        if (stored == null) {
            redisTemplate.opsForValue().set(avgKey, amount.toString());
            return false;
        }

        BigDecimal avgAmount = new BigDecimal(stored.toString());

        BigDecimal threshold = avgAmount.multiply(BigDecimal.valueOf(suspiciousAmountMultiplier));

        // update running average

        BigDecimal newAvg = avgAmount.add(amount).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);

        redisTemplate.opsForValue().set(avgKey, newAvg.toString());

        // Check if the amount exceeds  x times the average transaction value

        log.info("Amount check - amount: {} threshold {} suspicious: {}", amount, threshold,
                amount.compareTo(threshold) > 0);

        return amount.compareTo(threshold) > 0;

    }

    private boolean isBalanceCheckFailed(BigDecimal balance, BigDecimal amount) {
        if (balance.compareTo(BigDecimal.valueOf(minAmountForBalanceRule)) < 0) {
            // The balance is small, no need for percentage check, in case of fraud the lost is small
            return false;
        }

        BigDecimal maxAllowed = balance.multiply(BigDecimal.valueOf(maxBalancePercentage));
        log.info("Amount compared to balance percentage check: amount {}, balance {}, limit:{}", amount, balance,
                maxAllowed);
        return amount.compareTo(maxAllowed) > 0;
    }
}
