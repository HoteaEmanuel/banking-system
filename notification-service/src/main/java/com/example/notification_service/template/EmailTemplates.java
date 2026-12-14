package com.example.notification_service.template;

import com.example.notification_service.template.Content.Row;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** The wording of every email the service sends. The OTP text keeps the literal "Your OTP is: NNNNNN" that scripts/dev-test-data.sh greps. */
@Component
public class EmailTemplates {
    private final String currency;
    private final long otpValidMinutes;

    public EmailTemplates(@Value("${notification.currency:USD}") String currency, @Value("${otp.valid-minutes}") long otpValidMinutes) {
        this.currency = currency;
        this.otpValidMinutes = otpValidMinutes;
    }

    public static String masked(String accountNumber) {
        if (accountNumber == null || accountNumber.length() < 4) return "your account";
        return "•••• " + accountNumber.substring(accountNumber.length() - 4);
    }

    static String money(Object amount, String currency) {
        BigDecimal value = new BigDecimal(String.valueOf(amount)).setScale(2, RoundingMode.HALF_UP);
        return value.toPlainString() + " " + currency.toUpperCase();
    }

    public Content otp(String accountNumber, Object amount, String reason, String otp) {
        return new Content("Confirm your transfer", "Confirm your transfer",
                "We held a transfer of " + money(amount, currency) + " from account " + masked(accountNumber) + " because it looked unusual (" + reason + ").",
                otp,
                List.of(new Row("Amount", money(amount, currency)), new Row("Account", masked(accountNumber)), new Row("Valid for", otpValidMinutes + " minutes")),
                "Your OTP is: " + otp + ". Enter it in the app to release the money. If this was not you, ignore this email. "
                        + "A wrong code cancels the transfer and blocks the account.");
    }

    public Content debit(String accountNumber, Object amount, String transactionId) {
        return new Content("Money sent from " + masked(accountNumber), "Money sent",
                money(amount, currency) + " was taken from your account " + masked(accountNumber) + ".",
                null, List.of(new Row("Amount", "−" + money(amount, currency)), new Row("Account", masked(accountNumber)), new Row("Transaction", transactionId)),
                "Not you? Contact the bank right away.");
    }

    public Content credit(String accountNumber, Object amount, String transactionId) {
        return new Content("Money received on " + masked(accountNumber), "Money received",
                money(amount, currency) + " arrived in your account " + masked(accountNumber) + ".",
                null, List.of(new Row("Amount", "+" + money(amount, currency)), new Row("Account", masked(accountNumber)), new Row("Transaction", transactionId)),
                null);
    }

    public Content accountBlocked(String accountNumber, String reason) {
        return new Content("Your account " + masked(accountNumber) + " was blocked", "Account blocked",
                "We blocked your account " + masked(accountNumber) + " after suspicious activity.",
                null, List.of(new Row("Account", masked(accountNumber)), new Row("Reason", reason)),
                "Contact the bank immediately to get access back.");
    }

    public Content transferRefunded(String accountNumber, Object amount, String reason) {
        return new Content("Transfer cancelled and refunded", "Transfer cancelled",
                "Your transfer was cancelled and " + money(amount, currency) + " was returned to account " + masked(accountNumber) + ".",
                null, List.of(new Row("Refunded", money(amount, currency)), new Row("Account", masked(accountNumber)), new Row("Reason", reason)),
                null);
    }

    public Content paymentReceived(String accountNumber, Object amount, String paymentCurrency, String reference) {
        return new Content("Funds added to " + masked(accountNumber), "Funds added",
                money(amount, paymentCurrency) + " was added to your account " + masked(accountNumber) + ".",
                null, List.of(new Row("Amount", "+" + money(amount, paymentCurrency)), new Row("Account", masked(accountNumber)), new Row("Reference", reference)),
                null);
    }

    public Content paymentFailed(String accountNumber, Object amount, String paymentCurrency, String reference, String reason) {
        return new Content("Your payment failed", "Payment failed",
                "Your payment of " + money(amount, paymentCurrency) + " for account " + masked(accountNumber) + " did not go through. No money was added.",
                null, List.of(new Row("Amount", money(amount, paymentCurrency)), new Row("Reason", reason), new Row("Reference", reference)),
                null);
    }

    public Content paymentRefunded(String accountNumber, Object amount, String paymentCurrency, String reference, String reason) {
        return new Content("Your payment was refunded", "Payment refunded",
                "Your payment of " + money(amount, paymentCurrency) + " for account " + masked(accountNumber) + " was refunded to your card.",
                null, List.of(new Row("Refunded", money(amount, paymentCurrency)), new Row("Reason", reason), new Row("Reference", reference)),
                "It can take a few days to appear on your statement.");
    }
}
