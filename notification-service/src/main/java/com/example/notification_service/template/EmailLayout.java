package com.example.notification_service.template;

import com.example.notification_service.mail.EmailMessage;

import java.util.stream.Collectors;

/** Turns {@link Content} into a plain-text and an HTML body with one shared look. Every value is escaped in the HTML. */
public final class EmailLayout {
    private static final String NAVY = "#0f1b3d";
    private static final String BLUE = "#1d3fa8";

    private EmailLayout() {
    }

    public static EmailMessage render(String to, String holderName, Content c) {
        return new EmailMessage(to, c.subject(), text(holderName, c), html(holderName, c));
    }

    static String text(String holderName, Content c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hi ").append(firstName(holderName)).append(",\n\n").append(c.intro()).append("\n");
        if (c.highlight() != null) sb.append("\n    ").append(c.highlight()).append("\n");
        if (!c.rows().isEmpty()) {
            sb.append("\n");
            c.rows().forEach(r -> sb.append(r.label()).append(": ").append(r.value()).append("\n"));
        }
        if (c.footnote() != null) sb.append("\n").append(c.footnote()).append("\n");
        sb.append("\n-- Banking System");
        return sb.toString();
    }

    static String html(String holderName, Content c) {
        String rows = c.rows().stream().map(r ->
                "<tr><td style=\"padding:8px 0;color:#5d6b8a;font-size:14px\">" + esc(r.label())
                        + "</td><td style=\"padding:8px 0;text-align:right;font-size:14px;font-weight:600\">" + esc(r.value()) + "</td></tr>"
        ).collect(Collectors.joining());
        String highlight = c.highlight() == null ? "" :
                "<p style=\"margin:20px 0;padding:16px;background:#e8eefc;border-radius:10px;text-align:center;font-size:30px;"
                        + "letter-spacing:6px;font-weight:700;color:" + BLUE + "\">" + esc(c.highlight()) + "</p>";
        String footnote = c.footnote() == null ? "" :
                "<p style=\"margin:20px 0 0;font-size:13px;color:#5d6b8a\">" + esc(c.footnote()) + "</p>";
        return "<!doctype html><html><body style=\"margin:0;background:#f4f6fb;font-family:Inter,Arial,sans-serif;color:" + NAVY + "\">"
                + "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\" style=\"padding:24px\">"
                + "<table width=\"520\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:520px;background:#fff;border-radius:12px;overflow:hidden\">"
                + "<tr><td style=\"background:" + NAVY + ";color:#fff;padding:18px 24px;font-size:18px;font-weight:600\">Banking</td></tr>"
                + "<tr><td style=\"padding:24px\">"
                + "<h1 style=\"margin:0 0 12px;font-size:20px\">" + esc(c.heading()) + "</h1>"
                + "<p style=\"margin:0;font-size:15px;line-height:1.5\">Hi " + esc(firstName(holderName)) + ",<br><br>" + esc(c.intro()) + "</p>"
                + highlight
                + (rows.isEmpty() ? "" : "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-top:1px solid #e2e7f1;margin-top:8px\">" + rows + "</table>")
                + footnote
                + "</td></tr></table></td></tr></table></body></html>";
    }

    private static String firstName(String holderName) {
        if (holderName == null || holderName.isBlank()) return "there";
        return holderName.trim().split("\\s+")[0];
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
