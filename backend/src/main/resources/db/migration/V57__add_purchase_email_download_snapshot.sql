ALTER TABLE purchase_documents
    ADD COLUMN email_base_text TEXT,
    ADD COLUMN download_expires_at TIMESTAMPTZ;
