# Bulk HR emails and SMS

HR (anyone with the `BULK_MESSAGE_SEND` permission: HR_ADMIN and SYSTEM_ADMIN, after the HR step-up check) sends one
message to many staff from **Bulk messages** in the menu.

## How it works

1. Write a subject and message, and an SMS text if sending by SMS. Placeholders are filled in for each person:
   `{firstName}`, `{lastName}`, `{fullName}`, `{staffNumber}`, `{unit}`, `{designation}`. An unknown placeholder is
   refused. Email can carry one attachment of up to 5 MB.
2. Choose recipients: all serving staff (anyone not separated), or those matching a staff category, chosen units
   (each includes every unit under it) and a grade-level range, all combined; or hand-pick staff by name or number.
3. Choose email, SMS or both, and optionally a later time (up to a year ahead).
4. **Preview** shows how many people it reaches, how many have no usable email address or phone number (phone numbers
   come from staff profiles), how many have turned notifications off (they are skipped, as for other notifications),
   the SMS length in segments and one person's copy. **Send** asks for confirmation.
5. The message is sent in the background in batches; the page never waits for it. Recipients are worked out when sending
   starts, so a scheduled message reaches whoever matches at that time. **Sent and scheduled** shows each message and its
   delivery log: sent, failed (with the reason) or skipped (no address, or notifications off). **Retry failed** sends the
   failures again, to each person's current address. A scheduled message can be cancelled until it starts.

Sending runs in the server process: it resumes after a restart, and checks for due scheduled messages every minute.
`app.scheduling.enabled=false` stops the minute check (sending started from the page still happens).

## Email

Bulk email uses the same SMTP settings as notification emails (`app.mail.*`; on BREWSERVE `MAIL_ENABLED`, `MAIL_HOST`
and so on in `.env.production`). While email is off the page says so and only SMS can be chosen.

## SMS

| Setting | Default | Meaning |
| --- | --- | --- |
| `app.sms.provider` | `log` | `log` writes a line to the server log for each text and sends nothing (deliveries are marked sent with a "Log only" note). `http` sends through a gateway. |
| `app.sms.url` | | The gateway address messages are posted to (needed for `http`). |
| `app.sms.api-key` | `${SMS_API_KEY:}` | Read from the `SMS_API_KEY` environment variable. Never put the key in a properties file. |
| `app.sms.api-key-header` | `Authorization` | Header the key is sent in. |
| `app.sms.api-key-prefix` | `Bearer ` | Text put before the key in that header (set empty for a bare key). |
| `app.sms.sender-id` | `UniService` | Sender name shown on phones; usually at most 11 letters and registered with the provider. |
| `app.sms.to-field`, `from-field`, `message-field` | `to`, `from`, `message` | JSON field names, to match the gateway's API. |
| `app.sms.timeout-seconds` | `15` | How long to wait for the gateway. |
| `app.sms.max-segments` | `3` | Longest SMS HR may send, in segments. |
| `app.bulk-messages.batch-size` | `25` | Deliveries sent per batch. |

With `http`, each text is a `POST` of `{"to": "<phone>", "from": "<sender ID>", "message": "<text>"}` with
`Content-Type: application/json`; any 2xx answer counts as sent, anything else fails with the status and the provider's
answer as the reason. The API key is never logged, returned by the API or shown in the app: if a provider repeats it in
an answer it is replaced with `***`, and logs show only the last three digits of phone numbers.

SMS length: plain text fits 160 characters in one SMS and 153 per part once split; `^ { } [ ] ~ \ | €` count as two.
Any character outside the standard SMS alphabet (for example most emoji, or letters such as Ẹ) makes the whole text
Unicode: 70 characters, or 67 per part. The page shows the count as HR types.

On BREWSERVE set `SMS_PROVIDER`, `SMS_URL`, `SMS_API_KEY` and `SMS_SENDER_ID` in `.env.production`
(see `deploy/brewserve/env.example`).
