CREATE TABLE inquiry_confirmation_emails (
    inquiry_id UUID PRIMARY KEY
        REFERENCES project_inquiries(id) ON DELETE CASCADE,

    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMPTZ,

    claim_token UUID,
    lease_until TIMESTAMPTZ,
    last_error_code VARCHAR(64),

    CONSTRAINT chk_inquiry_confirmation_email_status
        CHECK (status IN (
            'PENDING',
            'PROCESSING',
            'SENT',
            'FAILED'
        )),

    CONSTRAINT chk_inquiry_confirmation_email_attempts
        CHECK (attempts >= 0),

    CONSTRAINT chk_inquiry_confirmation_email_sent_at
        CHECK (
            (status = 'SENT' AND sent_at IS NOT NULL)
            OR
            (status <> 'SENT' AND sent_at IS NULL)
        ),

    CONSTRAINT chk_inquiry_confirmation_email_claim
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

CREATE INDEX idx_inquiry_confirmation_emails_pending
    ON inquiry_confirmation_emails (available_at, created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_inquiry_confirmation_emails_processing
    ON inquiry_confirmation_emails (lease_until)
    WHERE status = 'PROCESSING';
