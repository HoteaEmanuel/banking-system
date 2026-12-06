package com.example.transaction_service.service;

import com.example.transaction_service.client.AccountServiceClient;
import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.dto.TransferRequestDTO;
import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.event.TransactionEventInitiated;
import com.example.transaction_service.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionService {
    private static final String TRANSACTION_INITIATED_TOPIC = "transaction.initiated";
    private static final String TRANSACTION_COMPLETED_TOPIC = "transaction.completed";
    private static final String TRANSACTION_REFUNDED_TOPIC = "transaction.refunded";
    private final TransactionRepository transactionRepository;
    private final AccountServiceClient accountServiceClient;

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
    public TransactionResponse transfer(TransferRequestDTO requestDTO) {
        log.info("TRANSFER : {} -> {} amount: {}", requestDTO.getSenderAccountNumber(),
                requestDTO.getReceiverAccountNumber(), requestDTO.getAmount());


        accountServiceClient.deductBalance(requestDTO.getSenderAccountNumber(), requestDTO.getAmount());

        Transaction transaction = new Transaction();
        transaction.setSenderAccountNumber(requestDTO.getSenderAccountNumber());
        transaction.setReceiverAccountNumber(requestDTO.getReceiverAccountNumber());
        transaction.setAmount(requestDTO.getAmount());
        transaction.setDescription(requestDTO.getDescription());
        transaction.setStatus(TransactionStatus.PROCESSING);
        transaction.setReferenceNumber(UUID.randomUUID().toString());

        transactionRepository.save(transaction);
        log.info("Transaction saved as PROCESSING: {}", transaction.getId());

        // SAGA STEP 2: PUBLISH TO FRAUD SERVICE TO CHECK
        TransactionEventInitiated transactionEventInitiated = new TransactionEventInitiated();
        transactionEventInitiated.setTransactionId(transaction.getId());
        transactionEventInitiated.setSenderAccountNumber(transaction.getSenderAccountNumber());
        transactionEventInitiated.setReceiverAccountNumber(transaction.getReceiverAccountNumber());
        transactionEventInitiated.setAmount(transaction.getAmount());
        transactionEventInitiated.setDescription(transaction.getDescription());


        kafkaTemplate.send(TRANSACTION_INITIATED_TOPIC, transaction.getId(), transactionEventInitiated);

        log.info("SAGA STEP 2 - TransactionEventInitiated published: {}", transaction.getId());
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
    public TransactionResponse getTransaction(String transactionId) {
        return mapToResponse(transactionRepository.findById(UUID.fromString(transactionId))
                .orElseThrow(() -> new RuntimeException("Transaction not found")));
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactionHistory(String accountNumber) {
        return transactionRepository.findAllBySenderAccountNumberOrderByCreatedAtDesc(accountNumber).stream().map(this::mapToResponse).toList();
    }

    @Transactional
    public TransactionResponse verifyOTP(String transactionId, String otp) {
        return null;
    }
}
