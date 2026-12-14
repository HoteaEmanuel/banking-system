package com.example.notification_service;

import com.example.notification_service.contact.AccountContact;
import com.example.notification_service.contact.AccountContactClient;
import com.example.notification_service.mail.EmailSender;
import com.example.notification_service.template.Content;
import com.example.notification_service.template.EmailLayout;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Finds who owns an account and emails them, at most once per event. A missing email is logged and skipped.
 * A failure to look up or send propagates, so the Kafka error handler can retry and finally dead-letter the event.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class Notifier {
    private final AccountContactClient contacts;
    private final EmailSender sender;
    private final DedupeGuard dedupe;

    /**
     * @param eventKey identifies the event and the kind of email, e.g. "otp:{transactionId}" or "credit:{transactionId}"
     * @return true if an email was handed to the sender, false if it was skipped (no address, or already sent)
     */
    public boolean notifyAccount(String accountNumber, String eventKey, Content content) {
        Optional<AccountContact> contact = contacts.find(accountNumber);
        if (contact.isEmpty()) {
            log.warn("No email address for account {}, skipping \"{}\"", accountNumber, content.subject());
            return false;
        }
        String key = eventKey + ":" + accountNumber;
        if (!dedupe.claim(key)) {
            log.info("Already emailed {} for {}, skipping", accountNumber, eventKey);
            return false;
        }
        try {
            sender.send(EmailLayout.render(contact.get().email(), contact.get().holderName(), content));
            return true;
        } catch (RuntimeException e) {
            dedupe.release(key);
            throw e;
        }
    }
}
