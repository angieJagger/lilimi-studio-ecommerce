ALTER TABLE garment_stock
    ADD COLUMN composition_pl VARCHAR(300),
    ADD COLUMN composition_en VARCHAR(300);

-- Initial composition for the existing demonstration garments.
UPDATE garment_stock
SET composition_pl = '100% bawełna',
    composition_en = '100% cotton';

ALTER TABLE garment_stock
    ADD CONSTRAINT chk_garment_stock_composition_pair
        CHECK (
            (composition_pl IS NULL AND composition_en IS NULL)
            OR
            (
                composition_pl IS NOT NULL
                AND composition_en IS NOT NULL
                AND length(btrim(composition_pl)) > 0
                AND length(btrim(composition_en)) > 0
            )
        );
