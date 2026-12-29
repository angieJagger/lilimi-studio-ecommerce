# Authentication and request security

Rate limits use persistent PostgreSQL counters in `request_rate_limits`.
Migration V28 renames the table created by V27 without removing counters.

## Limits

| Operation | Scope | Limit | Window |
| --- | --- | ---: | ---: |
| Login | Normalized email | 5 attempts | 5 minutes |
| Login | Source address | 30 attempts | 5 minutes |
| Login after verification | Normalized email | 5 attempts | 5 minutes |
| Inquiry | Source address | 5 attempts | 15 minutes |
| Registration | Source address | 10 attempts | 1 hour |
| Password reset request | Source address | 10 attempts | 15 minutes |
| Verification email resend | Source address | 10 attempts | 15 minutes |
| Download link resend | Source address | 5 attempts | 15 minutes |
| Product quantity check | Source address | 60 attempts | 1 minute |
| Order submission | Source address | 60 attempts | 15 minutes |
| Order creation | Source address | 10 created orders | 15 minutes |

Login limits are configurable through:

- `lilimi.security.login.account-attempts`
- `lilimi.security.login.verified-account-attempts`
- `lilimi.security.login.source-attempts`
- `lilimi.security.login.window-seconds`

Public-form limits are defined in `PublicFormRateLimiter`.

Account email delivery has additional per-account limits, described
in the account email protection section below.

## Behaviour

Login and public-form filters enforce source-based limits before
the corresponding operation is processed.

Order submission and order creation have separate limits.

The submission limit applies to incoming HTTP requests.
The creation limit is checked after matching the idempotency key,
request content and customer ownership. Replaying a saved submission
does not consume another order creation slot.

Order creation and its counter update share one transaction.
Failed order creation rolls back the creation counter update.

The source-aware order method is used by the HTTP controller.
Existing `submit()` methods remain available for trusted internal
calls without source-based limiting.

Requests rejected by the rate limit filters return HTTP 429 with
`Retry-After` and `Cache-Control: no-store`.

Rejected requests do not extend the fixed window.

Login and public-form filters return HTTP 503 if counter storage is
unavailable. They do not bypass protection.

## Adaptive login verification

Successful password authentication releases its account attempt.
The source attempt is never released.

When the account limit is exhausted and Turnstile is enabled, login
requires a Turnstile token issued for the `login` action. A valid token
grants an attempt from a separate, limited account budget.

| Situation | Response |
| --- | --- |
| Missing token | HTTP 403 `LOGIN_VERIFICATION_REQUIRED` |
| Rejected token | HTTP 403 `TURNSTILE_REJECTED` |
| Turnstile unavailable | HTTP 503 `TURNSTILE_UNAVAILABLE` |
| Verified budget exhausted | HTTP 429 `LOGIN_RATE_LIMITED` |
| Source limit exhausted | HTTP 429 `LOGIN_RATE_LIMITED` |

Rejected tokens do not consume the verified budget. Turnstile never
bypasses the source limit or administrator MFA. When Turnstile is
disabled, an exhausted account limit returns HTTP 429.

The response does not reveal whether the account exists.

## Storage and cleanup

Counters survive backend restarts and are shared by instances using the
same database.

Bucket keys are SHA-256 hashes of the scope and identifier. They do not
store plaintext email addresses or IP addresses, but deterministic hashes
are not anonymization.

`RateLimitCleanup` runs hourly and removes counters that expired more than
24 hours earlier. Its interval is configured through
`lilimi.security.rate-limit.cleanup-delay-ms`.

## Deployment

The backend must not be directly accessible from the internet.

With forwarded-header processing enabled, source-address protection
depends on a correctly configured trusted gateway. The Caddy configuration
removes incoming `Forwarded` headers and relies on Caddy's default handling
of `X-Forwarded-*` headers.

The deployment workflow does not copy the server's Caddyfile automatically.

## Limitations

People sharing one public IP address share source-based limits.

IP limits alone do not stop distributed abuse. An attacker may temporarily
exhaust a known account's login budget. Adaptive verification reduces this risk but does not eliminate it,
because the verified budget is also limited.

## Account email protection

Account email delivery supports the following operations:

- Customer registration and email verification.
- Verification email resend.
- Password reset requests.

Both delivery modes use a shared request service, persistent email
records and per-account rate limits.

### Per-account limits

| Email type | Cooldown | Maximum requests | Rolling window |
| --- | ---: | ---: | ---: |
| Password reset | 1 minute | 5 | 24 hours |
| Email verification | 1 minute | 5 | 24 hours |

Limits are evaluated independently for each account and email type
using request timestamps stored in `account_emails`.

Registration and verification resend share the same verification
email budget.

Rate-limited account email requests do not create additional queue
entries. Delivery retries do not consume additional request slots.

### Delivery modes

| Setting | Behaviour |
| --- | --- |
| `ACCOUNT_EMAILS_ENABLED=false` | Synchronous delivery within the calling transaction |
| `ACCOUNT_EMAILS_ENABLED=true` | Background delivery scheduled after transaction commit |

The default delivery mode is synchronous.

Enabling background delivery separates SMTP communication from
the transaction that accepts the account operation.

Rolling back the originating transaction also rolls back the
corresponding email request.

### Configuration

| Environment variable | Default | Description |
| --- | ---: | --- |
| `ACCOUNT_EMAILS_ENABLED` | `false` | Enable background delivery and recovery |
| `ACCOUNT_EMAIL_CONCURRENCY` | `2` | Number of delivery worker threads |
| `ACCOUNT_EMAIL_QUEUE_CAPACITY` | `50` | In-memory executor queue capacity |
| `ACCOUNT_EMAIL_RECOVERY_INTERVAL_SECONDS` | `30` | Delay between recovery scans in seconds |
| `ACCOUNT_EMAIL_RECOVERY_BATCH_SIZE` | `25` | Maximum records retrieved per recovery batch |

The in-memory executor queue is separate from the persistent
PostgreSQL queue.

### Token preparation

Verification and password reset tokens are generated during
email preparation.

Before issuing a token, the application checks that:

- The account still exists.
- The email request has not expired.
- The account credentials version matches the original request.
- The account remains eligible for the requested operation.

Obsolete requests are cancelled.

### Retry and recovery

Background delivery uses persistent records in `account_emails`,
introduced by migration V63.

Failed deliveries are retried according to `AccountEmailRetryPolicy`.

| Retry | Delay |
| ---: | ---: |
| 1 | 30 seconds |
| 2 | 1 minute |
| 3 | 2 minutes |
| 4 | 5 minutes |
| 5 | 15 minutes |
| 6 | 1 hour |
| 7 | 4 hours |

A request allows up to eight delivery attempts, including the
initial attempt. No further retry is scheduled when the next
attempt would reach or exceed the request expiration time.

Periodic recovery discovers outstanding work, including pending
requests and expired processing leases.

Database-backed recovery allows outstanding requests to survive
application restarts and temporary executor saturation.

### Delivery guarantees

SMTP delivery and database updates cannot be committed atomically.

If SMTP accepts a message but the application fails before recording
successful completion, a subsequent retry may deliver another message.

Delivery must therefore not be treated as exactly-once.

## Administrator multi-factor authentication

Administrator accounts support time-based one-time passwords (TOTP)
and single-use recovery codes.

TOTP secrets are encrypted using AES-256-GCM before being persisted
in PostgreSQL. Recovery codes are stored as hashes.

### Encryption key configuration

Configure the following environment variable on the deployment server:

`LILIMI_SECURITY_MFA_ENCRYPTION_KEY`

The value must be a Base64-encoded, cryptographically random 32-byte key.

- Generate a unique key for each independent deployment.
- Keep the same key across application restarts and deployments.
- Never commit the key to version control.
- Never include the key in application logs or support reports.
- Maintain a protected off-host backup of the key.

The deployment Compose override requires a non-empty encryption key.
The application validates its encoding and length when performing
MFA encryption or decryption.

### Key recovery and rotation

Restoring an existing database requires the corresponding encryption
key to decrypt previously stored TOTP secrets.

Replacing the key without re-encrypting existing secrets prevents
those secrets from being decrypted.

Key rotation must therefore be performed through a controlled
migration with a verified recovery procedure.

See [Deployment recovery](RECOVERY.md) for backup and restoration
procedures.

## Public form protection

Cloudflare Turnstile provides an additional verification layer
for supported public operations when enabled.

Configuration is provided through the following environment variables:

- `TURNSTILE_ENABLED`
- `TURNSTILE_SITE_KEY`
- `TURNSTILE_SECRET_KEY`
- `TURNSTILE_ALLOWED_HOSTNAMES`

Turnstile complements server-side rate limiting.
The secret key must remain accessible only to the backend.

## Inquiry confirmation email protection

Project inquiry confirmations have a separate recipient-based
rate limit in addition to source-address limits and Cloudflare
Turnstile verification.

### Recipient limit configuration

The `INQUIRY_CONFIRMATION_RECIPIENT_LIMIT_PER_HOUR` environment
variable defines the maximum number of confirmation requests
per recipient within a one-hour window.

The default value is `3`. The configured value must be a positive
integer.

### Recipient limit behaviour

The recipient address is normalized before rate limiting.
A separate persistent counter is maintained for each normalized
recipient address.

The one-hour window starts with the first accepted reservation.
Rejected reservations do not extend the window.

When the recipient limit is exhausted:

- The project inquiry is still accepted and persisted.
- Configured administrator notifications are still enqueued.
- No additional customer confirmation is enqueued.
- The HTTP response remains unchanged.

Disabled confirmations do not consume recipient limits.
Delivery retries do not consume additional reservations.

### Transactional guarantees

Recipient reservations participate in the inquiry creation
transaction. Rolling back the transaction also rolls back the
corresponding reservation.

Counters are stored in the shared PostgreSQL rate limit table
and survive application restarts.
