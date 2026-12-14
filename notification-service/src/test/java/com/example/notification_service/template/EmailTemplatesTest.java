package com.example.notification_service.template;

import com.example.notification_service.mail.EmailMessage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplatesTest {
    private final EmailTemplates templates = new EmailTemplates("USD", 5);

    @Test
    void accountNumbersAreMaskedToTheLastFourDigits() {
        assertThat(EmailTemplates.masked("123456789012")).isEqualTo("•••• 9012");
        assertThat(EmailTemplates.masked("12")).isEqualTo("your account");
    }

    @Test
    void amountsAlwaysShowTwoDecimalsAndTheCurrency() {
        assertThat(EmailTemplates.money(5, "usd")).isEqualTo("5.00 USD");
        assertThat(EmailTemplates.money(12.345, "EUR")).isEqualTo("12.35 EUR");
        assertThat(EmailTemplates.money("1000", "EUR")).isEqualTo("1000.00 EUR");
    }

    @Test
    void otpEmailKeepsTheLiteralLineTheDevScriptGreps() {
        EmailMessage m = EmailLayout.render("a@b.co", "Alice Johnson", templates.otp("123456789012", 900, "Unusual amount", "482913"));

        assertThat(m.text()).contains("Hi Alice,").contains("Your OTP is: 482913").contains("482913").contains("900.00 USD");
        assertThat(m.subject()).doesNotContain("482913"); // codes stay out of subjects: they end up in logs and lock-screen previews
        assertThat(m.html()).contains("482913").contains("Hi Alice");
    }

    @Test
    void theHtmlEscapesEveryValueSoUserTextCannotInjectMarkup() {
        Content c = new Content("s", "h", "intro <b>x</b>", null,
                java.util.List.of(new Content.Row("Reason", "<script>alert(1)</script> & \"quotes\"")), null);

        String html = EmailLayout.render("a@b.co", "<i>Eve</i>", c).html();

        assertThat(html).doesNotContain("<script>").doesNotContain("<b>x</b>").doesNotContain("<i>Eve</i>");
        assertThat(html).contains("&lt;script&gt;").contains("&amp;").contains("&quot;quotes&quot;");
    }

    @Test
    void aMissingNameFallsBackToThere() {
        assertThat(EmailLayout.render("a@b.co", null, templates.credit("123456789012", 1, "t")).text()).startsWith("Hi there,");
    }

    @Test
    void everyTemplateProducesASubjectAHeadingAndABody() {
        var all = java.util.List.of(
                templates.otp("123456789012", 1, "r", "123456"), templates.debit("123456789012", 1, "t"), templates.credit("123456789012", 1, "t"),
                templates.accountBlocked("123456789012", "r"), templates.transferRefunded("123456789012", 1, "r"),
                templates.paymentReceived("123456789012", 1, "eur", "PAY"), templates.paymentFailed("123456789012", 1, "eur", "PAY", "r"),
                templates.paymentRefunded("123456789012", 1, "eur", "PAY", "r"));

        assertThat(all).allSatisfy(c -> {
            assertThat(c.subject()).isNotBlank();
            assertThat(c.heading()).isNotBlank();
            assertThat(c.intro()).isNotBlank();
            assertThat(EmailLayout.render("a@b.co", "Alice", c).html()).startsWith("<!doctype html>");
        });
    }
}
