package com.example.notification_service.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Sends through spring.mail.* (Mailtrap: sandbox.smtp.mailtrap.io for the testing inbox, live.smtp.mailtrap.io for real delivery).
 * Active only when a username is configured; see application.yaml.
 */
@Component
@Slf4j
@ConditionalOnExpression("!'${spring.mail.username:}'.isEmpty()")
public class SmtpEmailSender implements EmailSender {
    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailSender(JavaMailSender mailSender, @Value("${notification.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    /** a***@example.com: enough to debug a delivery, not enough to collect addresses from the logs. */
    static String masked(String email) {
        int at = email.indexOf('@');
        return at <= 1 ? "***" + email.substring(Math.max(at, 0)) : email.charAt(0) + "***" + email.substring(at);
    }

    @Override
    public void send(EmailMessage message) {
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(message.text(), message.html()); // multipart/alternative: text first, then HTML
            mailSender.send(mime);
            log.info("Email sent to {}: {}", masked(message.to()), message.subject());
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not build the email for " + masked(message.to()), e);
        } catch (MailException e) {
            throw new IllegalStateException("Could not send the email to " + masked(message.to()) + ": " + e.getMessage(), e);
        }
    }
}
