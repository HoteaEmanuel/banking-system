package com.example.transaction_service.service;

import com.example.common.security.Caller;
import com.example.transaction_service.client.AccountServiceClient;
import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.dto.TransferRequestDTO;
import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.entity.TransactionType;
import com.example.transaction_service.exception.InvalidTransactionStateException;
import com.example.transaction_service.exception.TransactionNotFoundException;
import com.example.transaction_service.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {
    private static final Caller ALICE = new Caller("alice-id", false);
    private static final Caller BOB = new Caller("bob-id", false);
    private static final Caller ADMIN = new Caller("admin-id", true);
    private static final String SENDER = "111111111111";
    private static final String RECEIVER = "222222222222";
    private static final BigDecimal AMOUNT = new BigDecimal("25.00");

    @Mock TransactionRepository repository;
    @Mock AccountServiceClient accounts;
    @Mock RedisTemplate<String, Object> redis;
    @Mock ValueOperations<String, Object> redisValues;
    @Mock KafkaTemplate<String, Object> kafka;
    TransactionService service;

    @BeforeEach
    void setUp() {
        service = new TransactionService(repository, accounts, redis, kafka);
    }

    private static Transaction transaction(TransactionStatus status, String owner) {
        Transaction t = new Transaction();
        t.setId("t1");
        t.setUserId(owner);
        t.setSenderAccountNumber(SENDER);
        t.setReceiverAccountNumber(RECEIVER);
        t.setAmount(AMOUNT);
        t.setType(TransactionType.TRANSFER);
        t.setStatus(status);
        return t;
    }

    private static TransferRequestDTO transferRequest() {
        TransferRequestDTO dto = new TransferRequestDTO();
        dto.setSenderAccountNumber(SENDER);
        dto.setReceiverAccountNumber(RECEIVER);
        dto.setAmount(AMOUNT);
        dto.setDescription("rent");
        return dto;
    }

    @Nested
    class Transfer {
        @Test
        void ownershipIsCheckedBeforeAnyMoneyMoves() {
            when(repository.save(any(Transaction.class))).thenAnswer(i -> i.getArgument(0));

            service.transfer(ALICE, transferRequest());

            InOrder order = inOrder(accounts);
            order.verify(accounts).checkOwnedBy(SENDER, "alice-id");
            order.verify(accounts).deductBalance(SENDER, AMOUNT);
        }

        @Test
        void aSenderAccountThatIsNotTheCallersStopsEverythingBeforeTheDeduction() {
            when(accounts.checkOwnedBy(SENDER, "bob-id")).thenThrow(new IllegalStateException("404 from account-service"));

            assertThatThrownBy(() -> service.transfer(BOB, transferRequest())).isInstanceOf(IllegalStateException.class);

            verify(accounts, never()).deductBalance(anyString(), any());
            verify(accounts, never()).refundBalance(anyString(), any());
            verifyNoInteractions(repository, kafka);
        }

        @Test
        void savesAProcessingTransferOwnedByTheCallerAndPublishesItForTheFraudCheck() {
            when(repository.save(any(Transaction.class))).thenAnswer(i -> {
                Transaction t = i.getArgument(0);
                t.setId("t1");
                return t;
            });

            TransactionResponse response = service.transfer(ALICE, transferRequest());

            ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
            verify(repository).save(saved.capture());
            Transaction t = saved.getValue();
            assertThat(t.getUserId()).isEqualTo("alice-id");
            assertThat(t.getStatus()).isEqualTo(TransactionStatus.PROCESSING);
            assertThat(t.getType()).isEqualTo(TransactionType.TRANSFER);
            assertThat(t.getReferenceNumber()).isNotBlank();
            assertThat(t.getSenderAccountNumber()).isEqualTo(SENDER);
            assertThat(t.getReceiverAccountNumber()).isEqualTo(RECEIVER);
            verify(kafka).send(eq("transaction.initiated"), eq("t1"), any());
            assertThat(response.getStatus()).isEqualTo(TransactionStatus.PROCESSING);
        }

        @Test
        void ifSavingFailsAfterTheDeductionTheSenderIsRefundedAndTheErrorPropagates() {
            when(repository.save(any(Transaction.class))).thenThrow(new IllegalStateException("db down"));

            assertThatThrownBy(() -> service.transfer(ALICE, transferRequest())).isInstanceOf(IllegalStateException.class);

            verify(accounts).deductBalance(SENDER, AMOUNT);
            verify(accounts).refundBalance(SENDER, AMOUNT);
        }

        @Test
        void ifPublishingFailsAfterTheDeductionTheSenderIsRefunded() {
            when(repository.save(any(Transaction.class))).thenAnswer(i -> i.getArgument(0));
            when(kafka.send(anyString(), any(), any())).thenThrow(new IllegalStateException("kafka down"));

            assertThatThrownBy(() -> service.transfer(ALICE, transferRequest())).isInstanceOf(IllegalStateException.class);

            verify(accounts).refundBalance(SENDER, AMOUNT);
        }

        @Test
        void ifTheDeductionItselfFailsThereIsNothingToRefundAndNothingIsSaved() {
            when(accounts.deductBalance(SENDER, AMOUNT)).thenThrow(new IllegalStateException("insufficient funds"));

            assertThatThrownBy(() -> service.transfer(ALICE, transferRequest())).isInstanceOf(IllegalStateException.class);

            verify(accounts, never()).refundBalance(anyString(), any());
            verifyNoInteractions(repository, kafka);
        }
    }

    @Nested
    class Reading {
        @Test
        void ownerCanReadTheirTransaction() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED, "alice-id")));

            assertThat(service.getTransaction(ALICE, "t1").getId()).isEqualTo("t1");
        }

        @Test
        void anotherUserGetsNotFoundNotForbidden() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED, "alice-id")));

            assertThatThrownBy(() -> service.getTransaction(BOB, "t1")).isInstanceOf(TransactionNotFoundException.class);
        }

        @Test
        void adminCanReadAny() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED, "alice-id")));

            assertThat(service.getTransaction(ADMIN, "t1").getId()).isEqualTo("t1");
        }

        @Test
        void rowsFromBeforeOwnershipExistedHaveNoOwnerSoOnlyAdminsSeeThem() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED, null)));

            assertThatThrownBy(() -> service.getTransaction(ALICE, "t1")).isInstanceOf(TransactionNotFoundException.class);
            assertThat(service.getTransaction(ADMIN, "t1")).isNotNull();
        }

        @Test
        void unknownIdIsNotFound() {
            when(repository.findById("nope")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getTransaction(ALICE, "nope")).isInstanceOf(TransactionNotFoundException.class);
        }

        @Test
        void historyOfAnAccountRequiresOwnershipOfThatAccount() {
            when(repository.findAllBySenderAccountNumberOrderByCreatedAtDesc(SENDER))
                    .thenReturn(List.of(transaction(TransactionStatus.COMPLETED, "alice-id")));

            assertThat(service.getTransactionHistory(ALICE, SENDER)).hasSize(1);

            verify(accounts).checkOwnedBy(SENDER, "alice-id");
        }

        @Test
        void historyOfSomeoneElsesAccountIsRefusedBeforeTheDatabaseIsQueried() {
            when(accounts.checkOwnedBy(SENDER, "bob-id")).thenThrow(new IllegalStateException("404 from account-service"));

            assertThatThrownBy(() -> service.getTransactionHistory(BOB, SENDER)).isInstanceOf(IllegalStateException.class);

            verifyNoInteractions(repository);
        }

        @Test
        void adminReadsAnyHistoryWithoutAnOwnershipCall() {
            when(repository.findAllBySenderAccountNumberOrderByCreatedAtDesc(SENDER)).thenReturn(List.of());

            service.getTransactionHistory(ADMIN, SENDER);

            verifyNoInteractions(accounts);
        }
    }

    @Nested
    class VerifyOtp {
        private void pending() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.PENDING_VERIFICATION, "alice-id")));
        }

        private void storedOtp(Object value) {
            when(redis.opsForValue()).thenReturn(redisValues);
            when(redisValues.getAndDelete("verification:otpt1")).thenReturn(value);
        }

        @Test
        void onlyTheOwnerMayConfirmAndNobodyElseTouchesTheOtp() {
            pending();

            assertThatThrownBy(() -> service.verifyOTP(BOB, "t1", "123456")).isInstanceOf(TransactionNotFoundException.class);
            assertThatThrownBy(() -> service.verifyOTP(ADMIN, "t1", "123456")).isInstanceOf(TransactionNotFoundException.class);

            verifyNoInteractions(redis);
            verify(repository, never()).transition(anyString(), any(), any());
        }

        @Test
        void aTransactionThatDoesNotNeedVerificationIsRejected() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED, "alice-id")));

            assertThatThrownBy(() -> service.verifyOTP(ALICE, "t1", "123456")).isInstanceOf(InvalidTransactionStateException.class);

            verifyNoInteractions(redis);
        }

        @Test
        void correctOtpCompletesTheTransferAndPublishesIt() {
            pending();
            storedOtp("123456");
            when(repository.transition("t1", TransactionStatus.PENDING_VERIFICATION, TransactionStatus.COMPLETED)).thenReturn(1);

            TransactionResponse response = service.verifyOTP(ALICE, "t1", "123456");

            assertThat(response.getStatus()).isEqualTo(TransactionStatus.COMPLETED);
            assertThat(response.getCompletedAt()).isNotNull();
            verify(kafka).send(eq("transaction.completed"), eq("t1"), any());
            verify(accounts, never()).refundBalance(anyString(), any());
        }

        @Test
        void wrongOtpFailsTheTransferBlocksTheAccountAndRefundsTheSender() {
            pending();
            storedOtp("123456");
            when(repository.transition("t1", TransactionStatus.PENDING_VERIFICATION, TransactionStatus.FAILED)).thenReturn(1);

            TransactionResponse response = service.verifyOTP(ALICE, "t1", "000000");

            assertThat(response.getFailureReason()).contains("Wrong OTP");
            @SuppressWarnings("unchecked") ArgumentCaptor<Map<String, Object>> fraud = ArgumentCaptor.forClass(Map.class);
            verify(kafka).send(eq("fraud.detected"), eq("t1"), fraud.capture());
            assertThat(fraud.getValue()).containsEntry("accountNumber", SENDER);
            verify(accounts).refundBalance(SENDER, AMOUNT);
            verify(kafka).send(eq("transaction.refunded"), eq("t1"), any());
            verify(kafka, never()).send(eq("transaction.completed"), anyString(), any());
        }

        @Test
        void expiredOtpFailsAndRefundsButDoesNotBlockTheAccount() {
            pending();
            storedOtp(null);
            when(repository.transition("t1", TransactionStatus.PENDING_VERIFICATION, TransactionStatus.FAILED)).thenReturn(1);

            TransactionResponse response = service.verifyOTP(ALICE, "t1", "123456");

            assertThat(response.getFailureReason()).contains("expired");
            verify(accounts).refundBalance(SENDER, AMOUNT);
            verify(kafka, never()).send(eq("fraud.detected"), anyString(), any());
        }

        @Test
        void aConcurrentRequestThatLostTheRaceRunsNoSideEffects() {
            pending();
            storedOtp("123456");
            when(repository.transition("t1", TransactionStatus.PENDING_VERIFICATION, TransactionStatus.COMPLETED)).thenReturn(0);

            service.verifyOTP(ALICE, "t1", "123456");

            verify(kafka, never()).send(anyString(), anyString(), any());
            verify(accounts, never()).refundBalance(anyString(), any());
        }
    }

    @Nested
    class SagaEvents {
        @Test
        void cleanFraudResultCompletesAProcessingTransaction() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.PROCESSING, "alice-id")));

            service.processCleanResult("t1");

            verify(kafka).send(eq("transaction.completed"), eq("t1"), any());
            verify(repository).save(any(Transaction.class));
        }

        @Test
        void cleanFraudResultForAnythingNotProcessingIsIgnored() {
            when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.PENDING_VERIFICATION, "alice-id")));

            service.processCleanResult("t1");

            verifyNoInteractions(kafka);
        }

        @Test
        void creditFailureFailsTheCompletedTransferAndRefundsTheSender() {
            Transaction t = transaction(TransactionStatus.COMPLETED, "alice-id");
            when(repository.transition("t1", TransactionStatus.COMPLETED, TransactionStatus.FAILED)).thenReturn(1);
            when(repository.findById("t1")).thenReturn(Optional.of(t));

            service.processCreditFailed("t1", "receiver blocked");

            assertThat(t.getFailureReason()).contains("receiver blocked");
            verify(accounts).refundBalance(SENDER, AMOUNT);
            verify(kafka).send(eq("transaction.refunded"), eq("t1"), any());
        }

        @Test
        void duplicateCreditFailureEventDoesNotRefundTwice() {
            when(repository.transition("t1", TransactionStatus.COMPLETED, TransactionStatus.FAILED)).thenReturn(0);

            service.processCreditFailed("t1", "receiver blocked");

            verifyNoInteractions(accounts, kafka);
        }
    }
}
