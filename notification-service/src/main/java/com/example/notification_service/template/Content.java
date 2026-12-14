package com.example.notification_service.template;

import java.util.List;

/**
 * What an email says, independent of layout. {@code rows} are label/value pairs (amount, account, reference ...);
 * {@code highlight} is a single big value such as a one-time code.
 */
public record Content(String subject, String heading, String intro, String highlight, List<Row> rows, String footnote) {
    public record Row(String label, String value) {
    }
}
