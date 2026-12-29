ALTER TABLE products ADD COLUMN vat_rate INTEGER NOT NULL DEFAULT 23 CHECK (vat_rate BETWEEN 0 AND 100);
-- Historical orders retain unknown tax values; do not infer them from today's catalogue.
ALTER TABLE order_items ADD COLUMN vat_rate INTEGER CHECK (vat_rate BETWEEN 0 AND 100);
ALTER TABLE order_items ADD COLUMN net_total_in_grosz BIGINT;
ALTER TABLE order_items ADD COLUMN vat_total_in_grosz BIGINT;
ALTER TABLE order_items ADD CONSTRAINT ck_order_item_tax_snapshot CHECK (
  (vat_rate IS NULL AND net_total_in_grosz IS NULL AND vat_total_in_grosz IS NULL)
  OR (vat_rate IS NOT NULL AND net_total_in_grosz IS NOT NULL AND vat_total_in_grosz IS NOT NULL
      AND net_total_in_grosz >= 0 AND vat_total_in_grosz >= 0
      AND net_total_in_grosz + vat_total_in_grosz = line_total_in_grosz)
);
