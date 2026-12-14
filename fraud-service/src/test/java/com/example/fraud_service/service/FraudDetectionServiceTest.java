package com.example.fraud_service.service;

import com.example.fraud_service.client.AccountServiceClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Rules under test (configured below): max 5 transactions/minute, amount > 3x the running average, amount > 90% of a balance of at least 1000. */
@ExtendWith(MockitoExtension.class)
class FraudDetectionServiceTest {
    private static final String ACCOUNT = "111111111111";

    @Mock AccountServiceClient accounts;
    @Mock KafkaTemplate<String, Object> kafka;
    @Mock RedisTemplate<String, Object> redis;
    @Mock ValueOperations<String, Object> values;
    FraudDetectionService service;

    @BeforeEach
    void setUp() {
        service = new FraudDetectionService(accounts, kafka, redis);
        ReflectionTestUtils.setField(service, "maxTransactionsPerMinute", 5);
        ReflectionTestUtils.setField(service, "suspiciousAmountMultiplier", 3.0);
        ReflectionTestUtils.setField(service, "maxBalancePercentage", 0.9);
        ReflectionTestUtils.setField(service, "minAmountForBalanceRule", 1000.0);
        when(redis.opsForValue()).thenReturn(values);
    }

    private static Map<String, Object> payload(Object amount) {
        Map<String, Object> p = new HashMap<>();
        p.put("transactionId", "t1");
        p.put("senderAccountNumber", ACCOUNT);
        p.put("amount", amount);
        return p;
    }

    private void balanceIs(String balance) {
        when(accounts.getBalance(ACCOUNT)).thenReturn(new BigDecimal(balance));
    }

    private void velocityCount(long count) {
        when(values.increment("fraud:velocity" + ACCOUNT)).thenReturn(count);
    }

    private void averageIs(String avg) {
        when(values.get("fraud.avg_amount" + ACCOUNT)).thenReturn(avg);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> publishedTo(String topic) {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(kafka).send(eq(topic), eq("t1"), event.capture());
        return (Map<String, Object>) event.getValue();
    }

    private void assertClean() {
        Map<String, Object> event = publishedTo("fraud.check.clean");
        assertThat(event).containsEntry("transactionId", "t1").containsEntry("isFraud", false);
        verify(kafka, never()).send(eq("verification.required"), anyString(), any());
    }

    private void assertSuspicious(String reasonPart) {
        Map<String, Object> event = publishedTo("verification.required");
        assertThat(event).containsEntry("transactionId", "t1").containsEntry("accountNumber", ACCOUNT);
        assertThat((String) event.get("reason")).contains(reasonPart);
        verify(kafka, never()).send(eq("fraud.check.clean"), anyString(), any());
    }

    @Test
    void firstSmallTransactionIsCleanAndStartsTheAverageAndTheVelocityWindow() {
        balanceIs("500.00");
        velocityCount(1);
        averageIs(null);

        service.checkTransaction(payload(10));

        assertClean();
        verify(redis).expire("fraud:velocity" + ACCOUNT, 60, TimeUnit.SECONDS);
        verify(values).set("fraud.avg_amount" + ACCOUNT, "10");
    }

    @Test
    void windowIsOnlyStartedByTheFirstTransactionNotExtendedByLaterOnes() {
        balanceIs("500.00");
        velocityCount(3);
        averageIs("10");

        service.checkTransaction(payload(10));

        verify(redis, never()).expire(anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void sixthTransactionInAMinuteIsSuspiciousAndTheOtherRulesAreNotEvenConsulted() {
        balanceIs("500.00");
        velocityCount(6);

        service.checkTransaction(payload(10));

        assertSuspicious("Velocity");
        verify(values, never()).get(anyString());
    }

    @Test
    void fifthTransactionInAMinuteIsStillAllowed() {
        balanceIs("500.00");
        velocityCount(5);
        averageIs("10");

        service.checkTransaction(payload(10));

        assertClean();
    }

    @Test
    void amountMoreThanThreeTimesTheAverageIsSuspiciousAndTheAverageStillMoves() {
        balanceIs("500.00");
        velocityCount(2);
        averageIs("100");

        service.checkTransaction(payload(301));

        assertSuspicious("Unusual transaction amount");
        verify(values).set("fraud.avg_amount" + ACCOUNT, "200.50");
    }

    @Test
    void amountExactlyThreeTimesTheAverageIsNotSuspicious() {
        balanceIs("500.00");
        velocityCount(2);
        averageIs("100");

        service.checkTransaction(payload(300));

        assertClean();
    }

    @Test
    void amountAboveNinetyPercentOfALargeBalanceIsSuspicious() {
        balanceIs("2000.00");
        velocityCount(2);
        averageIs("5000");

        service.checkTransaction(payload("1801.00"));

        assertSuspicious("90%");
    }

    @Test
    void amountExactlyNinetyPercentOfTheBalanceIsAllowed() {
        balanceIs("2000.00");
        velocityCount(2);
        averageIs("5000");

        service.checkTransaction(payload("1800.00"));

        assertClean();
    }

    @Test
    void smallBalancesAreExemptFromThePercentageRule() {
        balanceIs("500.00");
        velocityCount(2);
        averageIs("5000");

        service.checkTransaction(payload("499.00"));

        assertClean();
    }

    @Test
    void emptyBalanceSkipsThePercentageRule() {
        balanceIs("0.00");
        velocityCount(2);
        averageIs("5000");

        service.checkTransaction(payload("10"));

        assertClean();
    }

    @Test
    void firstEverTransactionCanStillTripTheBalanceRule() {
        balanceIs("2000.00");
        velocityCount(1);
        averageIs(null);

        service.checkTransaction(payload("1900"));

        assertSuspicious("90%");
    }

    @Test
    void amountsArrivingAsNumbersOrStringsAreBothUnderstood() {
        balanceIs("500.00");
        velocityCount(2);
        averageIs("100");

        service.checkTransaction(payload(12.5));

        assertClean();
    }
}
