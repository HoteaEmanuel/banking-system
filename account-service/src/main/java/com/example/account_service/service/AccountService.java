package com.example.account_service.service;

import com.example.common.security.Caller;

import com.example.account_service.dto.AccountContactResponse;
import com.example.account_service.dto.AccountResponseDTO;
import com.example.account_service.dto.CreateAccountRequestDTO;
import com.example.account_service.entity.Account;
import com.example.account_service.entity.AccountStatus;
import com.example.account_service.entity.AccountType;
import com.example.account_service.exception.AccountNotActiveException;
import com.example.account_service.exception.AccountNotFoundException;
import com.example.account_service.exception.InsufficientFundsException;
import com.example.account_service.mapper.AccountMapper;
import com.example.account_service.entity.ProcessedPayment;
import com.example.account_service.repository.AccountRepository;
import com.example.account_service.repository.ProcessedPaymentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;

import java.math.BigDecimal;
import java.security.SecureRandom;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {
    private final AccountRepository accountRepository;
    private final AccountMapper accountMapper;
    private final ProcessedPaymentRepository processedPaymentRepository;

    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public AccountResponseDTO createAccount(String userId, CreateAccountRequestDTO requestDTO) {
        log.info("CREATING ACCOUNT FOR user {}", userId);

        Account account = new Account();
        account.setUserId(userId);
        account.setAccountHolderName(requestDTO.getAccountHolderName());
        account.setEmail(requestDTO.getEmail());
        account.setAccountType(requestDTO.getAccountType());
        account.setAccountStatus(AccountStatus.ACTIVE);
        account.setPhone(requestDTO.getPhone());
        account.setBalance(requestDTO.getInitialDeposit());
        account.setAccountNumber(generateAccountNumber());
        account.setDailyTransactionLimit(
                requestDTO.getAccountType() == AccountType.SAVING ? new BigDecimal("5000") : new BigDecimal("10000"));

        Account savedAccount = accountRepository.save(account);

        log.info("Account created: {}", savedAccount);

        return accountMapper.toResponse(savedAccount);
    }


    /**
     * Returns the account associated with the account number
     *
     * @param accountNumber
     * @return
     */
    @Transactional(readOnly = true)
    public AccountResponseDTO getAccount(Caller caller, String accountNumber) {
        return accountMapper.toResponse(findVisible(caller, accountNumber));
    }


    private Account findVisible(Caller caller, String accountNumber) {
        return this.accountRepository.findByAccountNumber(accountNumber)
                .filter(a -> caller.admin() || a.getUserId().equals(caller.userId()))
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    /** The caller's own accounts. */
    @Transactional(readOnly = true)
    public Page<AccountResponseDTO> getMyAccounts(Caller caller, Pageable pageable) {
        return accountRepository.findByUserId(caller.userId(), pageable).map(accountMapper::toResponse);
    }

    /**
     * Returns the balance
     *
     * @param accountNumber
     * @return
     */
    @Transactional(readOnly = true)
    public BigDecimal getBalance(Caller caller, String accountNumber) {
        return findVisible(caller, accountNumber).getBalance();
    }

    /**
     * Balance for internal callers (fraud-service) that act for the system, not for a user, so there is no
     * ownership check. Only reachable on the service's own port: the gateway denies this path to the outside.
     */
    @Transactional(readOnly = true)
    public BigDecimal getBalanceInternal(String accountNumber) {
        return this.accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber)).getBalance();
    }

    /**
     * Internal: the holder's name and email, for notification-service to address emails. No owner check.
     */
    @Transactional(readOnly = true)
    public AccountContactResponse getContactInternal(String accountNumber) {
        Account account = this.accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
        return new AccountContactResponse(account.getAccountHolderName(), account.getEmail());
    }

    /**
     * Block account - called by Fraud Detection Service
     *
     * @param accountNumber
     */
    @Transactional
    public void blockAccount(String accountNumber) {

        log.info("Blocking account: {}", accountNumber);
        Account account = this.accountRepository.findByAccountNumberAndAccountStatus(accountNumber,
                        AccountStatus.ACTIVE)
                .orElseThrow(() -> new AccountNotActiveException(accountNumber));
        account.setAccountStatus(AccountStatus.BLOCKED);
        log.info("Account blocked: {}", account);
    }


    /**
     * Deduct balance from sender account
     * Called by Transaction Server
     *
     * @param accountNumber
     * @param amount
     */
    @Transactional
    public void deductBalance(String accountNumber, BigDecimal amount) {
        requirePositive(amount);
        log.info("Deduct balance {} from account: {}", amount, accountNumber);

        Account account = this.accountRepository.findByAccountNumberAndAccountStatus(accountNumber,
                        AccountStatus.ACTIVE)
                .orElseThrow(() -> new AccountNotActiveException(accountNumber));

        if (account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(accountNumber);
        }
        account.setBalance(account.getBalance().subtract(amount));
        log.info("Balance updated. New balance: {}", account.getBalance());
    }

    /**
     * Credit balance
     * Called by Transaction Server via Kafka
     *
     * @param accountNumber
     * @param amount
     */
    @Transactional
    public void creditBalance(String accountNumber, BigDecimal amount) {
        requirePositive(amount);
        log.info("Crediting account: {} with amount {}", accountNumber, amount);
        Account account = this.accountRepository.findByAccountNumberAndAccountStatus(accountNumber,
                        AccountStatus.ACTIVE)
                .orElseThrow(() -> new AccountNotActiveException(accountNumber));

        account.setBalance(account.getBalance().add(amount));
        log.info("Balance Credited. New Balance: {}", account.getBalance());
    }


    /**
     * Credits a completed top-up payment to the account, exactly once per payment id.
     * The "already processed" marker is saved in the same transaction as the balance change.
     * BLOCKED accounts are credited too (the customer's card was already charged);
     * CLOSED or missing accounts are rejected.
     *
     * @return true if the account was credited, false if this payment was already credited
     * @throws AccountNotActiveException if the account is closed or does not exist
     */
    @Transactional
    public boolean creditPayment(String paymentId, String accountNumber, BigDecimal amount) {
        requirePositive(amount);
        if (processedPaymentRepository.existsById(paymentId)) {
            log.info("Payment {} was already credited - ignoring duplicate", paymentId);
            return false;
        }
        if (accountRepository.refundIfNotClosed(accountNumber, amount, AccountStatus.CLOSED) == 0) {
            throw new AccountNotActiveException(accountNumber);
        }
        processedPaymentRepository.saveAndFlush(new ProcessedPayment(paymentId, accountNumber, amount, null));
        log.info("Payment {} credited {} to account {}", paymentId, amount, accountNumber);
        return true;
    }

    /**
     * Refund a sender after a failed/cancelled transfer.
     * Unlike creditBalance this also works on BLOCKED accounts (the account may have been
     * blocked because of this very transaction). A CLOSED or missing account fails loudly.
     */
    @Transactional
    public void refundBalance(String accountNumber, BigDecimal amount) {
        requirePositive(amount);
        log.info("Refunding account: {} with amount {}", accountNumber, amount);
        if (accountRepository.refundIfNotClosed(accountNumber, amount, AccountStatus.CLOSED) == 0) {
            throw new AccountNotActiveException(accountNumber);
        }
    }

    /**
     * A negative amount would turn a deduct into a credit (and a credit/refund into a debit).
     */
    private void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }

    /**
     * Returns one page of accounts (newest first).
     */
    @Transactional(readOnly = true)
    public Page<AccountResponseDTO> getAllAccounts(Pageable pageable) {
        return this.accountRepository.findAll(pageable).map(accountMapper::toResponse);
    }

    /**
     * Generates unique 12 digit number
     * @return accountNumber
     */
    private String generateAccountNumber() {

        String accountNumber;
        do {
            long number = secureRandom.nextLong(1_000_000_000_000L);

            accountNumber = String.format("%012d", number);

        } while (accountRepository.existsByAccountNumber(accountNumber));

        return accountNumber;
    }
}
