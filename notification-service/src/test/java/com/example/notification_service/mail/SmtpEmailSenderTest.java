package com.example.notification_service.mail;

import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailSenderTest {
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final SmtpEmailSender sender = new SmtpEmailSender(mailSender, "no-reply@banking.local");
    private final EmailMessage message = new EmailMessage("alice@example.com", "Hello é", "plain body", "<p>html body</p>");

    @Test
    void buildsAMultipartMessageWithFromToSubjectAndBothBodies() throws Exception {
        MimeMessage mime = new JavaMailSenderImpl().createMimeMessage();
        when(mailSender.createMimeMessage()).thenReturn(mime);

        sender.send(message);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        MimeMessage m = sent.getValue();
        m.saveChanges();
        assertThat(m.getFrom()[0].toString()).isEqualTo("no-reply@banking.local");
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("alice@example.com");
        assertThat(m.getSubject()).isEqualTo("Hello é");
        var out = new java.io.ByteArrayOutputStream();
        m.writeTo(out);
        String raw = out.toString("UTF-8");
        assertThat(raw).contains("multipart/alternative").contains("text/plain").contains("text/html");
        assertThat(m.getContent()).isInstanceOf(Multipart.class);
    }

    @Test
    void aSmtpFailureSurfacesAsAnExceptionSoTheCallerCanRetryOrLogIt() {
        when(mailSender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
        doThrow(new MailSendException("535 auth failed")).when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> sender.send(message)).isInstanceOf(IllegalStateException.class).hasMessageContaining("a***@example.com");
    }

    @Test
    void addressesAreMaskedInLogsAndErrors() {
        assertThat(SmtpEmailSender.masked("alice@example.com")).isEqualTo("a***@example.com");
        assertThat(SmtpEmailSender.masked("a@example.com")).isEqualTo("***@example.com");
    }

    @Test
    void theErrorMessageDoesNotRevealTheFullAddress() {
        when(mailSender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
        doThrow(new MailSendException("535 auth failed")).when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> sender.send(message)).hasMessageNotContaining("alice@example.com");
    }
}
