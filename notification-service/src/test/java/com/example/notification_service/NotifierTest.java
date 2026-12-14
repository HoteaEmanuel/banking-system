package com.example.notification_service;

import com.example.notification_service.contact.AccountContact;
import com.example.notification_service.contact.AccountContactClient;
import com.example.notification_service.mail.EmailMessage;
import com.example.notification_service.mail.EmailSender;
import com.example.notification_service.template.Content;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotifierTest {
    private final AccountContactClient contacts = mock(AccountContactClient.class);
    private final EmailSender sender = mock(EmailSender.class);
    private final DedupeGuard dedupe = mock(DedupeGuard.class);
    private final Notifier notifier = new Notifier(contacts, sender, dedupe);
    private final Content content = new Content("Subject", "Heading", "Intro", null, List.of(), null);

    @Test
    void sendsTheEmailToTheAccountHoldersAddressGreetingThemByName() {
        when(contacts.find("111")).thenReturn(Optional.of(new AccountContact("Alice Johnson", "alice@example.com")));

        when(dedupe.claim("otp:t1:111")).thenReturn(true);

        assertThat(notifier.notifyAccount("111", "otp:t1", content)).isTrue();

        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(sender).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("alice@example.com");
        assertThat(sent.getValue().subject()).isEqualTo("Subject");
        assertThat(sent.getValue().text()).startsWith("Hi Alice,");
    }

    @Test
    void anAccountWithoutAnEmailIsSkippedNotAnError() {
        when(contacts.find("111")).thenReturn(Optional.empty());

        assertThat(notifier.notifyAccount("111", "otp:t1", content)).isFalse();

        verify(sender, never()).send(any());
        verify(dedupe, never()).claim(any());
    }

    @Test
    void anEventAlreadyEmailedToThisAccountIsNotSentAgain() {
        when(contacts.find("111")).thenReturn(Optional.of(new AccountContact("Alice", "alice@example.com")));
        when(dedupe.claim("otp:t1:111")).thenReturn(false);

        assertThat(notifier.notifyAccount("111", "otp:t1", content)).isFalse();

        verify(sender, never()).send(any());
    }

    @Test
    void aFailedSendReleasesTheClaimSoTheRetryCanSendAndTheFailureIsReported() {
        when(contacts.find("111")).thenReturn(Optional.of(new AccountContact("Alice", "alice@example.com")));
        when(dedupe.claim("otp:t1:111")).thenReturn(true);
        doThrow(new IllegalStateException("smtp down")).when(sender).send(any());

        assertThatThrownBy(() -> notifier.notifyAccount("111", "otp:t1", content)).isInstanceOf(IllegalStateException.class);

        verify(dedupe).release("otp:t1:111");
    }

    @Test
    void aFailedContactLookupIsReportedWithoutClaimingAnything() {
        when(contacts.find("111")).thenThrow(new IllegalStateException("account-service down"));

        assertThatThrownBy(() -> notifier.notifyAccount("111", "otp:t1", content)).isInstanceOf(IllegalStateException.class);

        verify(dedupe, never()).claim(any());
    }
}
