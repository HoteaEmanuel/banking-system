package com.example.notification_service.mail;

/** Delivers an email. SMTP (Mailtrap) when credentials are configured, otherwise it is only logged. */
public interface EmailSender {
    void send(EmailMessage message);
}
