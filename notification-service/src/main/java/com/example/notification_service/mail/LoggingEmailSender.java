package com.example.notification_service.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Fallback when no SMTP credentials are set: the email is written to the log (dev only, it shows OTPs). */
@Component
@Slf4j
@ConditionalOnExpression("'${spring.mail.username:}'.isEmpty()")
public class LoggingEmailSender implements EmailSender {
    @Override
    public void send(EmailMessage message) {
        log.info("------------------------------------------------------------");
        log.info("Email to: {}", message.to());
        log.info("Subject: {}", message.subject());
        log.info("Message: {}", message.text().replaceAll("\\s*\\R\\s*", " "));
        log.info("------------------------------------------------------------");
    }
}
