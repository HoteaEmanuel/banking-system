package com.example.account_service.service;

import com.example.account_service.dto.AccountResponseDTO;
import com.example.account_service.dto.CreateAccountRequestDTO;
import com.example.account_service.entity.Account;
import com.example.account_service.entity.AccountStatus;
import com.example.account_service.entity.AccountType;
import com.example.account_service.entity.ProcessedPayment;
import com.example.account_service.exception.AccountNotActiveException;
import com.example.account_service.exception.AccountNotFoundException;
import com.example.account_service.exception.InsufficientFundsException;
import com.example.account_service.mapper.AccountMapper;
import com.example.account_service.repository.AccountRepository;
import com.example.account_service.repository.ProcessedPaymentRepository;
import com.example.common.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {
    private static final Caller ALICE = new Caller("alice-id", false);
    private static final Caller BOB = new Caller("bob-id", false);
    private static final Caller ADMIN = new Caller("admin-id", true);
    private static final String NUMBER = "123456789012";

    @Mock AccountRepository accountRepository;
    @Mock ProcessedPaymentRepository processedPaymentRepository;
    AccountService service;

    @BeforeEach
    void setUp() {
        service = new AccountService(accountRepository, new AccountMapper(), processedPaymentRepository);
    }

    private static Account account(String owner, String balance, AccountStatus status) {
        return Account.builder().id("id-1").accountNumber(NUMBER).userId(owner).accountHolderName("Alice Johnson")
                .email("alice@example.com").phone("0711000001").accountType(AccountType.SAVING).accountStatus(status)
                .balance(new BigDecimal(balance)).dailyTransactionLimit(new BigDecimal("5000")).build();
    }

    private void accountExists(Account a) {
        when(accountRepository.findByAccountNumberAndAccountStatus(NUMBER, AccountStatus.ACTIVE)).thenReturn(Optional.of(a));
    }

    private CreateAccountRequestDTO createRequest(AccountType type) {
        return new CreateAccountRequestDTO("Alice Johnson", "alice@example.com", "0711000001", new BigDecimal("250.00"), type);
    }

    @Nested
    class Create {
        @Test
        void accountBelongsToTheCallerAndStartsActiveWithTheDeposit() {
            when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));

            AccountResponseDTO response = service.createAccount("alice-id", createRequest(AccountType.SAVING));

            ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
            verify(accountRepository).save(saved.capture());
            assertThat(saved.getValue().getUserId()).isEqualTo("alice-id");
            assertThat(saved.getValue().getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
            assertThat(saved.getValue().getBalance()).isEqualByComparingTo("250.00");
            assertThat(response.getUserId()).isEqualTo("alice-id");
        }

        @Test
        void accountNumberHasTwelveDigits() {
            when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));

            AccountResponseDTO response = service.createAccount("alice-id", createRequest(AccountType.CURRENT));

            assertThat(response.getAccountNumber()).matches("\\d{12}");
        }

        @Test
        void savingGetsTheLowerDailyLimitOtherTypesTheHigherOne() {
            when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));

            assertThat(service.createAccount("u", createRequest(AccountType.SAVING)).getDailyTransactionLimit()).isEqualByComparingTo("5000");
            assertThat(service.createAccount("u", createRequest(AccountType.CURRENT)).getDailyTransactionLimit()).isEqualByComparingTo("10000");
            assertThat(service.createAccount("u", createRequest(AccountType.FIXED_DEPOSIT)).getDailyTransactionLimit()).isEqualByComparingTo("10000");
        }

        @Test
        void aGeneratedNumberThatAlreadyExistsIsRetried() {
            when(accountRepository.existsByAccountNumber(anyString())).thenReturn(true, false);
            when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));

            service.createAccount("u", createRequest(AccountType.SAVING));

            verify(accountRepository, org.mockito.Mockito.times(2)).existsByAccountNumber(anyString());
        }
    }

    @Nested
    class Visibility {
        @Test
        void ownerSeesTheirAccountAndBalance() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account("alice-id", "100.00", AccountStatus.ACTIVE)));

            assertThat(service.getAccount(ALICE, NUMBER).getAccountNumber()).isEqualTo(NUMBER);
            assertThat(service.getBalance(ALICE, NUMBER)).isEqualByComparingTo("100.00");
        }

        @Test
        void someoneElsesAccountLooksLikeAMissingOne() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account("alice-id", "100.00", AccountStatus.ACTIVE)));

            assertThatThrownBy(() -> service.getAccount(BOB, NUMBER)).isInstanceOf(AccountNotFoundException.class);
            assertThatThrownBy(() -> service.getBalance(BOB, NUMBER)).isInstanceOf(AccountNotFoundException.class);
        }

        @Test
        void adminSeesAnyAccount() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account("alice-id", "100.00", AccountStatus.ACTIVE)));

            assertThat(service.getAccount(ADMIN, NUMBER).getUserId()).isEqualTo("alice-id");
        }

        @Test
        void missingAccountIsNotFound() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getAccount(ALICE, NUMBER)).isInstanceOf(AccountNotFoundException.class);
        }

        @Test
        void myAccountsAreLookedUpByTheCallersUserIdNeverAnotherOne() {
            var pageable = PageRequest.of(0, 20);
            when(accountRepository.findByUserId("alice-id", pageable))
                    .thenReturn(new PageImpl<>(List.of(account("alice-id", "1.00", AccountStatus.ACTIVE))));

            assertThat(service.getMyAccounts(ALICE, pageable).getContent()).hasSize(1);
            verify(accountRepository, never()).findAll(any(org.springframework.data.domain.Pageable.class));
        }
    }

    @Nested
    class InternalBalance {
        @Test
        void returnsTheBalanceOfAnyAccountWithoutAnOwnerCheck() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account("someone-else", "77.70", AccountStatus.ACTIVE)));

            assertThat(service.getBalanceInternal(NUMBER)).isEqualByComparingTo("77.70");
        }

        @Test
        void blockedAccountsAreReadableToo() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account("x", "5.00", AccountStatus.BLOCKED)));

            assertThat(service.getBalanceInternal(NUMBER)).isEqualByComparingTo("5.00");
        }

        @Test
        void missingAccountIsNotFound() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getBalanceInternal(NUMBER)).isInstanceOf(AccountNotFoundException.class);
        }
    }

    @Nested
    class ContactInternal {
        @Test
        void returnsTheHolderNameAndEmailWithoutAnOwnerCheck() {
            Account a = account("someone-else", "5.00", AccountStatus.ACTIVE);
            a.setAccountHolderName("Alice Johnson");
            a.setEmail("alice@example.com");
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(a));

            var contact = service.getContactInternal(NUMBER);

            assertThat(contact.holderName()).isEqualTo("Alice Johnson");
            assertThat(contact.email()).isEqualTo("alice@example.com");
        }

        @Test
        void missingAccountIsNotFound() {
            when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getContactInternal(NUMBER)).isInstanceOf(AccountNotFoundException.class);
        }
    }

    @Nested
    class Deduct {
        @Test
        void reducesTheBalance() {
            Account a = account("alice-id", "100.00", AccountStatus.ACTIVE);
            accountExists(a);

            service.deductBalance(NUMBER, new BigDecimal("40.50"));

            assertThat(a.getBalance()).isEqualByComparingTo("59.50");
        }

        @Test
        void exactBalanceCanBeSpent() {
            Account a = account("alice-id", "100.00", AccountStatus.ACTIVE);
            accountExists(a);

            service.deductBalance(NUMBER, new BigDecimal("100.00"));

            assertThat(a.getBalance()).isEqualByComparingTo("0");
        }

        @Test
        void moreThanTheBalanceIsRejectedAndNothingChanges() {
            Account a = account("alice-id", "100.00", AccountStatus.ACTIVE);
            accountExists(a);

            assertThatThrownBy(() -> service.deductBalance(NUMBER, new BigDecimal("100.01")))
                    .isInstanceOf(InsufficientFundsException.class);
            assertThat(a.getBalance()).isEqualByComparingTo("100.00");
        }

        @Test
        void blockedClosedOrMissingAccountIsRejected() {
            when(accountRepository.findByAccountNumberAndAccountStatus(NUMBER, AccountStatus.ACTIVE)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deductBalance(NUMBER, BigDecimal.TEN)).isInstanceOf(AccountNotActiveException.class);
        }

        @Test
        void zeroNegativeAndNullAmountsAreRejectedBeforeTouchingTheAccount() {
            assertThatThrownBy(() -> service.deductBalance(NUMBER, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.deductBalance(NUMBER, new BigDecimal("-5"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.deductBalance(NUMBER, null)).isInstanceOf(IllegalArgumentException.class);
            verify(accountRepository, never()).findByAccountNumberAndAccountStatus(anyString(), any());
        }
    }

    @Nested
    class Credit {
        @Test
        void increasesTheBalance() {
            Account a = account("alice-id", "100.00", AccountStatus.ACTIVE);
            accountExists(a);

            service.creditBalance(NUMBER, new BigDecimal("25.25"));

            assertThat(a.getBalance()).isEqualByComparingTo("125.25");
        }

        @Test
        void inactiveAccountCannotBeCredited() {
            when(accountRepository.findByAccountNumberAndAccountStatus(NUMBER, AccountStatus.ACTIVE)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.creditBalance(NUMBER, BigDecimal.ONE)).isInstanceOf(AccountNotActiveException.class);
        }

        @Test
        void nonPositiveAmountIsRejected() {
            assertThatThrownBy(() -> service.creditBalance(NUMBER, new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class Refund {
        @Test
        void refundGoesThroughTheAtomicUpdateThatSkipsOnlyClosedAccounts() {
            when(accountRepository.refundIfNotClosed(NUMBER, new BigDecimal("10"), AccountStatus.CLOSED)).thenReturn(1);

            service.refundBalance(NUMBER, new BigDecimal("10"));

            verify(accountRepository).refundIfNotClosed(NUMBER, new BigDecimal("10"), AccountStatus.CLOSED);
        }

        @Test
        void closedOrMissingAccountFailsLoudly() {
            when(accountRepository.refundIfNotClosed(eq(NUMBER), any(), eq(AccountStatus.CLOSED))).thenReturn(0);

            assertThatThrownBy(() -> service.refundBalance(NUMBER, BigDecimal.TEN)).isInstanceOf(AccountNotActiveException.class);
        }

        @Test
        void nonPositiveAmountIsRejected() {
            assertThatThrownBy(() -> service.refundBalance(NUMBER, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
            verify(accountRepository, never()).refundIfNotClosed(any(), any(), any());
        }
    }

    @Nested
    class PaymentCredit {
        @Test
        void firstDeliveryCreditsAndRecordsThePayment() {
            when(processedPaymentRepository.existsById("pay-1")).thenReturn(false);
            when(accountRepository.refundIfNotClosed(NUMBER, new BigDecimal("50.00"), AccountStatus.CLOSED)).thenReturn(1);

            assertThat(service.creditPayment("pay-1", NUMBER, new BigDecimal("50.00"))).isTrue();

            ArgumentCaptor<ProcessedPayment> marker = ArgumentCaptor.forClass(ProcessedPayment.class);
            verify(processedPaymentRepository).saveAndFlush(marker.capture());
            assertThat(marker.getValue().getPaymentId()).isEqualTo("pay-1");
        }

        @Test
        void duplicateDeliveryIsIgnoredSoTheAccountIsNeverCreditedTwice() {
            when(processedPaymentRepository.existsById("pay-1")).thenReturn(true);

            assertThat(service.creditPayment("pay-1", NUMBER, new BigDecimal("50.00"))).isFalse();

            verify(accountRepository, never()).refundIfNotClosed(any(), any(), any());
            verify(processedPaymentRepository, never()).saveAndFlush(any());
        }

        @Test
        void closedAccountIsRejectedAndNoMarkerIsSaved() {
            when(processedPaymentRepository.existsById("pay-2")).thenReturn(false);
            when(accountRepository.refundIfNotClosed(any(), any(), any())).thenReturn(0);

            assertThatThrownBy(() -> service.creditPayment("pay-2", NUMBER, BigDecimal.TEN))
                    .isInstanceOf(AccountNotActiveException.class);
            verify(processedPaymentRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Block {
        @Test
        void activeAccountBecomesBlocked() {
            Account a = account("alice-id", "100.00", AccountStatus.ACTIVE);
            accountExists(a);

            service.blockAccount(NUMBER);

            assertThat(a.getAccountStatus()).isEqualTo(AccountStatus.BLOCKED);
        }

        @Test
        void accountThatIsNotActiveCannotBeBlockedAgain() {
            when(accountRepository.findByAccountNumberAndAccountStatus(NUMBER, AccountStatus.ACTIVE)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.blockAccount(NUMBER)).isInstanceOf(AccountNotActiveException.class);
        }
    }
}
