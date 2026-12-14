package com.example.notification_service.service;

import com.example.notification_service.Notifier;
import com.example.notification_service.template.Content;
import com.example.notification_service.template.EmailTemplates;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The consumer decides who gets which email; the Notifier is mocked, so the addressed account and the content are what is asserted. */
class NotificationEventConsumerTest {
    private final Notifier notifier = mock(Notifier.class);
    private final NotificationEventConsumer consumer = new NotificationEventConsumer(notifier, new EmailTemplates("USD", 5));

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private List<Content> sentTo(String account, int times) {
        ArgumentCaptor<Content> c = ArgumentCaptor.forClass(Content.class);
        verify(notifier, times(times)).notifyAccount(eq(account), anyString(), c.capture());
        return c.getAllValues();
    }

    @Test
    void otpEmailCarriesTheCodeTheAmountAndTheValidityAndGoesToTheAccount() {
        consumer.consumeTransactionOtpEvent(map("accountNumber", "111111111111", "transactionId", "t1", "otp", "482913",
                "reason", "Unusual transaction amount", "amount", 900));

        Content c = sentTo("111111111111", 1).get(0);
        assertThat(c.highlight()).isEqualTo("482913");
        assertThat(c.footnote()).contains("Your OTP is: 482913");
        assertThat(c.intro()).contains("900.00 USD").contains("Unusual transaction amount");
        assertThat(c.rows()).extracting(Content.Row::value).contains("5 minutes");
    }

    @Test
    void aFailureIsNotSwallowedSoTheKafkaErrorHandlerCanRetryAndDeadLetterIt() {
        when(notifier.notifyAccount(any(), anyString(), any())).thenThrow(new IllegalStateException("smtp down"));

        assertThatThrownBy(() -> consumer.consumePaymentCompletedEvent(map("paymentId", "p1", "accountNumber", "1111", "amount", 1,
                "currency", "eur", "referenceNumber", "PAY-1"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anOtpEventThatCannotBeHandledFailsSoKafkaRetriesItInsteadOfDroppingTheCode() {
        when(notifier.notifyAccount(any(), anyString(), any())).thenThrow(new IllegalStateException("smtp down"));

        assertThatThrownBy(() -> consumer.consumeTransactionOtpEvent(map("accountNumber", "1111", "otp", "1", "amount", 1)))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void completedTransferEmailsTheSenderADebitAndTheReceiverACreditEachOnTheirOwnAccount() {
        consumer.consumeTransactionCompletedEvent(map("senderAccountNumber", "111111111111", "receiverAccountNumber", "222222222222",
                "transactionId", "t1", "amount", 250));

        Content debit = sentTo("111111111111", 1).get(0);
        Content credit = sentTo("222222222222", 1).get(0);
        assertThat(debit.heading()).isEqualTo("Money sent");
        assertThat(debit.rows()).extracting(Content.Row::value).contains("−250.00 USD");
        assertThat(credit.heading()).isEqualTo("Money received");
        assertThat(credit.rows()).extracting(Content.Row::value).contains("+250.00 USD");
    }

    @Test
    void theReceiverStillGetsTheCreditWhenTheSendersEmailFails() {
        when(notifier.notifyAccount(eq("111111111111"), anyString(), any())).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> consumer.consumeTransactionCompletedEvent(map("senderAccountNumber", "111111111111",
                "receiverAccountNumber", "222222222222", "transactionId", "t1", "amount", 5))).isInstanceOf(IllegalStateException.class);

        // the failure is reported (so the event is retried), but the receiver was still emailed
        verify(notifier).notifyAccount(eq("222222222222"), eq("credit:t1"), any());
    }

    @Test
    void eachEmailKindGetsItsOwnEventKeySoARetryOnlySendsWhatIsMissing() {
        consumer.consumeTransactionCompletedEvent(map("senderAccountNumber", "111111111111", "receiverAccountNumber", "222222222222",
                "transactionId", "t9", "amount", 5));

        verify(notifier).notifyAccount(eq("111111111111"), eq("debit:t9"), any());
        verify(notifier).notifyAccount(eq("222222222222"), eq("credit:t9"), any());
    }

    @Test
    void fraudEmailTellsTheCustomerTheAccountIsBlockedAndWhy() {
        consumer.consumeFraudDetectedEvent(map("accountNumber", "333333333333", "transactionId", "t3", "reason", "Wrong OTP"));

        Content c = sentTo("333333333333", 1).get(0);
        assertThat(c.heading()).isEqualTo("Account blocked");
        assertThat(c.rows()).extracting(Content.Row::value).contains("Wrong OTP");
    }

    @Test
    void refundEmailNamesTheAccountTheAmountAndTheReason() {
        consumer.consumeTransactionRefundedEvent(map("transactionId", "t4", "accountNumber", "444444444444", "amount", 75.5, "reason", "OTP expired"));

        Content c = sentTo("444444444444", 1).get(0);
        assertThat(c.intro()).contains("75.50 USD").contains("•••• 4444");
        assertThat(c.rows()).extracting(Content.Row::value).contains("OTP expired");
    }

    @Test
    void paymentEmailsUseThePaymentsOwnCurrencyInUpperCase() {
        Map<String, Object> p = map("paymentId", "p1", "referenceNumber", "PAY-1", "accountNumber", "555555555555", "amount", 50, "currency", "eur", "reason", "Card declined");

        consumer.consumePaymentCompletedEvent(p);
        consumer.consumePaymentFailedEvent(p);
        consumer.consumePaymentRefundedEvent(p);

        assertThat(sentTo("555555555555", 3)).allSatisfy(c -> assertThat(c.intro()).contains("50.00 EUR"));
    }

    @Test
    void aMalformedEventThrowsSoItGoesStraightToTheDeadLetterTopic() {
        assertThatThrownBy(() -> consumer.consumePaymentCompletedEvent(map("paymentId", "p1"))) // no account, amount ...
                .isInstanceOf(NullPointerException.class);

        verify(notifier, never()).notifyAccount(any(), anyString(), any());
    }
}
