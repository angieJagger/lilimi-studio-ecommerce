ALTER TABLE products
    ADD COLUMN max_order_quantity INTEGER,
    ADD CONSTRAINT ck_products_max_order_quantity
        CHECK (
            max_order_quantity IS NULL
            OR (
                product_type <> 'digital'
                AND max_order_quantity > 0
            )
        );

COMMENT ON COLUMN products.max_order_quantity IS
    'Optional per-product quantity limit for a single order. NULL uses the default shop policy.';
