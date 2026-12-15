ALTER TABLE order_submissions
    ADD COLUMN hash_version SMALLINT NOT NULL DEFAULT 1;

ALTER TABLE order_submissions
    ADD CONSTRAINT ck_order_submissions_hash_version
        CHECK (hash_version IN (1, 2));
