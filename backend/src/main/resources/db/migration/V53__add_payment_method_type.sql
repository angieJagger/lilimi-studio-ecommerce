ALTER TABLE order_payment_attempts
    ADD COLUMN payment_method_type VARCHAR(64);

ALTER TABLE order_payment_attempts
    ADD CONSTRAINT ck_payment_attempt_method_type CHECK (
        payment_method_type IS NULL
        OR (
            length(trim(payment_method_type)) > 0
            AND payment_method_type = trim(payment_method_type)
        )
    );
