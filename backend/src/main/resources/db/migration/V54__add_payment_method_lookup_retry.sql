ALTER TABLE order_payment_attempts
    ADD COLUMN payment_method_lookup_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN payment_method_lookup_next_at TIMESTAMPTZ;

ALTER TABLE order_payment_attempts
    ADD CONSTRAINT ck_payment_method_lookup_attempts CHECK (
        payment_method_lookup_attempts >= 0
    );

CREATE INDEX idx_payment_method_lookup_pending
    ON order_payment_attempts (
        payment_method_lookup_next_at,
        created_at,
        id
    )
    WHERE status = 'succeeded'
      AND payment_method_type IS NULL;
