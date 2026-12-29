ALTER TABLE order_payment_attempts
    ADD COLUMN payment_method_lookup_permanently_failed
        BOOLEAN NOT NULL DEFAULT FALSE;
