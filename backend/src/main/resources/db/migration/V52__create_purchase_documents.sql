CREATE TABLE purchase_documents (
    order_id UUID PRIMARY KEY REFERENCES orders(id) ON DELETE CASCADE,
    paid_at TIMESTAMPTZ NOT NULL,
    sandbox BOOLEAN NOT NULL,
    recipient TEXT,
    subject TEXT,
    document_text TEXT,
    pdf BYTEA,
    status VARCHAR(16) NOT NULL DEFAULT 'pending',
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMPTZ,
    last_error_code VARCHAR(64),
    CHECK (status IN ('pending', 'sent', 'failed')),
    CHECK ((status = 'sent') = (sent_at IS NOT NULL)),
    CHECK ((pdf IS NULL AND recipient IS NULL AND subject IS NULL AND document_text IS NULL)
        OR (pdf IS NOT NULL AND recipient IS NOT NULL AND subject IS NOT NULL AND document_text IS NOT NULL))
);
CREATE INDEX idx_purchase_documents_pending
    ON purchase_documents (next_attempt_at, created_at)
    WHERE status = 'pending';
