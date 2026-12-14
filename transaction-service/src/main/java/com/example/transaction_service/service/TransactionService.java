package com.example.transaction_service.service;

import com.example.common.security.Caller;
import com.example.transaction_service.client.AccountServiceClient;
import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.dto.TransferRequestDTO;
import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.exception.TransactionNotFoundException;
import com.example.transaction_service.exception.InvalidTransactionStateException;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.entity.TransactionType;
import com.example.transaction_service.event.TransactionCompletedEvent;
import com.example.transaction_service.event.TransactionInitiatedEvent;
import com.example.transaction_service.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionService {
    private static final String TRANSACTION_INITIATED_TOPIC = "transaction.initiated";
    private static final String TRANSACTION_COMPLETED_TOPIC = "transaction.completed";
    private static final String TRANSACTION_REFUNDED_TOPIC = "transaction.refunded";
    private static final String FRAUD_DETECTED_TOPIC = "fraud.detected";
    private final TransactionRepository transactionRepository;
    private final AccountServiceClient accountServiceClient;
    private final RedisTemplate<String, Object> redisTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;


    /**
     * SAGA STEP - 1: Initiate transfer
     * Deducts from server via feign
     * Saves transaction as processing
     * Publish event to Kafka for fraud check
     *
     * @param requestDTO
     * @return
     */
    @Transactional
    public TransactionResponse transfer(Caller caller, TransferRequestDTO requestDTO) {
        log.info("TRANSFER : {} -> {} amount: {}", requestDTO.getSenderAccountNumber(),
                requestDTO.getReceiverAccountNumber(), requestDTO.getAmount());


        // The sender account must be the caller's own (404 from account-service otherwise). Nothing has moved yet.
        accountServiceClient.checkOwnedBy(requestDTO.getSenderAccountNumber(), caller.userId());

        accountServiceClient.deductBalance(requestDTO.getSenderAccountNumber(), requestDTO.getAmount());

        Transaction transaction;
        // The balance was already deducted in another service; a local DB rollback cannot undo that,
        // so if anything below fails the sender must be refunded explicitly.
        try {
            transaction = new Transaction();
            transaction.setUserId(caller.userId());
            transaction.setSenderAccountNumber(requestDTO.getSenderAccountNumber());
            transaction.setReceiverAccountNumber(requestDTO.getReceiverAccountNumber());
            transaction.setAmount(requestDTO.getAmount());
            transaction.setDescription(requestDTO.getDescription());
            transaction.setType(TransactionType.TRANSFER);
            transaction.setStatus(TransactionStatus.PROCESSING);
            transaction.setReferenceNumber(UUID.randomUUID().toString());

            transactionRepository.save(transaction);
            log.info("Transaction saved as PROCESSING: {}", transaction.getId());

            // SAGA STEP 2: PUBLISH TO FRAUD SERVICE TO CHECK
            TransactionInitiatedEvent transactionEventInitiated = new TransactionInitiatedEvent();
            transactionEventInitiated.setTransactionId(transaction.getId());
            transactionEventInitiated.setSenderAccountNumber(transaction.getSenderAccountNumber());
            transactionEventInitiated.setReceiverAccountNumber(transaction.getReceiverAccountNumber());
            transactionEventInitiated.setAmount(transaction.getAmount());
            transactionEventInitiated.setDescription(transaction.getDescription());


            kafkaTemplate.send(TRANSACTION_INITIATED_TOPIC, transaction.getId(), transactionEventInitiated);

            log.info("SAGA STEP 2 - TransactionEventInitiated published: {}", transaction.getId());
        } catch (RuntimeException e) {
            log.error("Transfer {} -> {} failed after deducting the sender, refunding {}: {}",
                    requestDTO.getSenderAccountNumber(), requestDTO.getReceiverAccountNumber(),
                    requestDTO.getAmount(), e.getMessage());
            accountServiceClient.refundBalance(requestDTO.getSenderAccountNumber(), requestDTO.getAmount());
            throw e;
        }

        return mapToResponse(transaction);
    }


    public TransactionResponse mapToResponse(Transaction transaction) {
        TransactionResponse transactionResponse = new TransactionResponse();
        transactionResponse.setId(transaction.getId());
        transactionResponse.setSenderAccountNumber(transaction.getSenderAccountNumber());
        transactionResponse.setReceiverAccountNumber(transaction.getReceiverAccountNumber());
        transactionResponse.setAmount(transaction.getAmount());
        transactionResponse.setDescription(transaction.getDescription());
        transactionResponse.setStatus(transaction.getStatus());
        transactionResponse.setType(transaction.getType());
        transactionResponse.setReferenceNumber(transaction.getReferenceNumber());
        transactionResponse.setCreatedAt(transaction.getCreatedAt());
        transactionResponse.setCompletedAt(transaction.getCompletedAt());
        transactionResponse.setFailureReason(transaction.getFailureReason());
        return transactionResponse;
    }


    @Transactional(readOnly = true)
    public TransactionResponse getTransaction(Caller caller, String transactionId) {
        Transaction transaction = findTransaction(transactionId);
        // Somebody else's transaction looks like a missing one. Admins can read any.
        if (!caller.admin() && !caller.userId().equals(transaction.getUserId())) {
            throw new TransactionNotFoundException(transactionId);
        }
        return mapToResponse(transaction);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactionHistory(Caller caller, String accountNumber) {
        if (!caller.admin()) {
            accountServiceClient.checkOwnedBy(accountNumber, caller.userId());
        }
        return transactionRepository.findAllBySenderAccountNumberOrderByCreatedAtDesc(accountNumber).stream()
                .map(this::mapToResponse).toList();
    }

    @Transactional
    public TransactionResponse verifyOTP(Caller caller, String transactionId, String otp) {
        Transaction transaction = findTransaction(transactionId);

        // Only the user who started the transfer may confirm it (admins cannot: the OTP is the owner's approval)
        if (!caller.userId().equals(transaction.getUserId())) {
            throw new TransactionNotFoundException(transactionId);
        }

        if (transaction.getStatus() != TransactionStatus.PENDING_VERIFICATION) {
            log.error("Transaction {} does not need verification", transactionId);
            throw new InvalidTransactionStateException("Transaction verification is not required");
        }

        String otpKey = "verification:otp" + transactionId;

        // Atomic read + delete: the OTP can be consumed by one caller only
        Object stored = redisTemplate.opsForValue().getAndDelete(otpKey);
        boolean expired = stored == null;
        boolean correct = !expired && stored.toString().equals(otp);

        // Only one concurrent caller can win this transition; the loser must not run any side effect
        TransactionStatus target = correct ? TransactionStatus.COMPLETED : TransactionStatus.FAILED;
        if (transactionRepository.transition(transactionId, TransactionStatus.PENDING_VERIFICATION, target) == 0) {
            log.warn("Transaction {} was already handled by another request", transactionId);
            return mapToResponse(findTransaction(transactionId));
        }

        Transaction current = findTransaction(transactionId);

        if (correct) {
            log.info("OTP verified successfully - completing transaction {}", transactionId);
            completeTransaction(current);
        } else if (expired) {
            log.warn("OTP expired for transaction {}", transactionId);
            compensateTransaction(current, "OTP expired - transaction cancelled and amount refunded");
        } else {
            log.warn("Wrong OTP - blocking and refunding account for transaction: {}", transactionId);
            blockAccountAndCompensate(current,
                    "Wrong OTP entered - transaction cancelled and account blocked for security");
        }
        return mapToResponse(current);
    }

    private Transaction findTransaction(String transactionId) {
        return transactionRepository.findById(transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));
    }

    private void blockAccountAndCompensate(Transaction transaction, String reason) {
        Map<String, Object> payload = new HashMap<>();

        payload.put("transactionId", transaction.getId());
        payload.put("accountNumber", transaction.getSenderAccountNumber());
        payload.put("reason", reason);

        kafkaTemplate.send(FRAUD_DETECTED_TOPIC, transaction.getId(), payload);
        log.warn("fraud.detected published - account: {} will be blocked, please contact the bank",
                transaction.getSenderAccountNumber());

        // Compensation
        compensateTransaction(transaction, reason);
    }


    private void completeTransaction(Transaction transaction) {
        transaction.setStatus(TransactionStatus.COMPLETED);
        transaction.setCompletedAt(LocalDateTime.now());
        transactionRepository.save(transaction);

        TransactionCompletedEvent transactionCompletedEvent = new TransactionCompletedEvent(transaction.getId(),
                transaction.getSenderAccountNumber(), transaction.getReceiverAccountNumber(), transaction.getAmount(),
                transaction.getDescription());

        kafkaTemplate.send(TRANSACTION_COMPLETED_TOPIC, transaction.getId(), transactionCompletedEvent);
        log.info("TRANSACTION COMPLETED : {}",
                transaction.getId());

    }

    public void processCleanResult(String transactionId) {
        Transaction transaction = findTransaction(transactionId);
        if (transaction.getStatus() != TransactionStatus.PROCESSING) {
            log.warn("Ignoring clean fraud result for transaction {} in status {}", transactionId,
                    transaction.getStatus());
            return;
        }
        completeTransaction(transaction);
    }

    /**
     * The receiver could not be credited (blocked/closed/missing): fail the transaction and
     * refund the sender. Only the first event for a COMPLETED transaction wins; duplicates are ignored.
     * Sender and amount come from our own record, never from the event payload.
     */
    @Transactional
    public void processCreditFailed(String transactionId, String reason) {
        if (transactionRepository.transition(transactionId, TransactionStatus.COMPLETED,
                TransactionStatus.FAILED) == 0) {
            log.warn("Ignoring credit failure for transaction {} - not COMPLETED (already handled?)", transactionId);
            return;
        }
        Transaction transaction = findTransaction(transactionId);
        transaction.setFailureReason(reason);
        compensateTransaction(transaction, "Receiver could not be credited - " + reason);
    }

    private void compensateTransaction(Transaction transaction, String reason) {
        log.warn("SAGA COMPENSATION - refunding: {} amount: {}", transaction.getSenderAccountNumber(),
                transaction.getAmount());

        transaction.setFailureReason(reason);
        transactionRepository.save(transaction);

        accountServiceClient.refundBalance(transaction.getSenderAccountNumber(), transaction.getAmount());

        Map<String, Object> payload = new HashMap<>();

        payload.put("transactionId", transaction.getId());
        payload.put("accountNumber", transaction.getSenderAccountNumber());
        payload.put("amount", transaction.getAmount());
        payload.put("reason", reason);

        kafkaTemplate.send(TRANSACTION_REFUNDED_TOPIC, transaction.getId(), payload);

        log.info("SAGA COMPENSATION COMPLETED - {} refunded to {}", transaction.getAmount(),
                transaction.getSenderAccountNumber());

    }
}
