package com.example.notification_service.mail;

/** A finished email: plain-text and HTML bodies of the same content. */
public record EmailMessage(String to, String subject, String text, String html) {
}
