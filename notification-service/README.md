# notification-service

Turns Kafka events (OTP, transfers, fraud blocks, payments) into emails.

Flow: event -> `NotificationEventConsumer` -> `Notifier` -> account-service `GET /api/v1/accounts/{n}/internal/contact`
(holder name + email, cached 5 min) -> `EmailTemplates` + `EmailLayout` (text + HTML) -> `EmailSender`.

## Sending with Mailtrap

Emails are sent over SMTP only when `MAILTRAP_USERNAME` is set. Without it they are written to the log
(`LoggingEmailSender`), which is what `scripts/dev-test-data.sh otp` reads.

| Variable | Email Testing (fake inbox, dev) | Email Sending (real delivery) |
|---|---|---|
| `MAILTRAP_HOST` | `sandbox.smtp.mailtrap.io` (default) | `live.smtp.mailtrap.io` |
| `MAILTRAP_PORT` | `2525` (default) | `587` |
| `MAILTRAP_USERNAME` | the inbox's SMTP username | `api` |
| `MAILTRAP_PASSWORD` | the inbox's SMTP password | the API token |
| `MAIL_FROM` | anything, e.g. `no-reply@banking.local` | an address on a verified sending domain |

Set them in the environment of the process (shell, or the IDE run configuration), for example:

    MAILTRAP_USERNAME=... MAILTRAP_PASSWORD=... scripts/dev.sh restart notification-service

Check the values against Mailtrap's current docs; they can change.

## Behaviour to know
- The recipient is the email stored on the **account** (prefilled from the login email in the UI), not the login email.
- An account without an email, or an unknown account, is logged and skipped.
- OTP failures are rethrown so Kafka retries; the other listeners log and drop (retry / dead-letter / de-duplication are not built yet).
