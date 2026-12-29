CREATE TABLE account_emails (
    id UUID PRIMARY KEY,

    account_id UUID NOT NULL
        REFERENCES user_accounts(id) ON DELETE CASCADE,

    email_type VARCHAR(32) NOT NULL,
    language VARCHAR(2) NOT NULL,
    credentials_version BIGINT NOT NULL,

    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,

    claim_token UUID,
    lease_until TIMESTAMPTZ,
    last_error_code VARCHAR(64),

    CONSTRAINT chk_account_email_type
        CHECK (email_type IN (
            'PASSWORD_RESET',
            'EMAIL_VERIFICATION'
        )),

    CONSTRAINT chk_account_email_language
        CHECK (language IN ('pl', 'en')),

    CONSTRAINT chk_account_email_credentials_version
        CHECK (credentials_version >= 0),

    CONSTRAINT chk_account_email_status
        CHECK (status IN (
            'PENDING',
            'PROCESSING',
            'SENT',
            'FAILED',
            'CANCELLED'
        )),

    CONSTRAINT chk_account_email_attempts
        CHECK (attempts >= 0),

    CONSTRAINT chk_account_email_expiry
        CHECK (expires_at > created_at),

    CONSTRAINT chk_account_email_sent_at
        CHECK (
            (status = 'SENT' AND sent_at IS NOT NULL)
            OR
            (status <> 'SENT' AND sent_at IS NULL)
        ),

    CONSTRAINT chk_account_email_claim
        CHECK (
            (
                status = 'PROCESSING'
                AND claim_token IS NOT NULL
                AND lease_until IS NOT NULL
            )
            OR
            (
                status <> 'PROCESSING'
                AND claim_token IS NULL
                AND lease_until IS NULL
            )
        )
);

CREATE INDEX idx_account_emails_pending
    ON account_emails (available_at, created_at, id)
    WHERE status = 'PENDING';

CREATE INDEX idx_account_emails_processing
    ON account_emails (lease_until, id)
    WHERE status = 'PROCESSING';

CREATE INDEX idx_account_emails_account_type_created
    ON account_emails (account_id, email_type, created_at DESC);
