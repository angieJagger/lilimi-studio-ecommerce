ALTER TABLE purchase_documents
    ADD COLUMN delivery_claim_id UUID,
    ADD COLUMN delivery_claim_until TIMESTAMPTZ,
    ADD CONSTRAINT chk_purchase_document_delivery_claim
        CHECK (
            (delivery_claim_id IS NULL AND delivery_claim_until IS NULL)
            OR
            (delivery_claim_id IS NOT NULL AND delivery_claim_until IS NOT NULL)
        );
