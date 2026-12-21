ALTER TABLE quotes ADD COLUMN quote_number integer;
WITH numbered AS (
    SELECT id, row_number() OVER (PARTITION BY organization_id ORDER BY created_at,id)::integer AS number
    FROM quotes
)
UPDATE quotes q SET quote_number=n.number FROM numbered n WHERE q.id=n.id;
ALTER TABLE quotes ALTER COLUMN quote_number SET NOT NULL;
ALTER TABLE quotes ADD CONSTRAINT quotes_number_positive CHECK (quote_number > 0);
ALTER TABLE quotes ADD CONSTRAINT quotes_org_number_unique UNIQUE (organization_id,quote_number);

ALTER TABLE quotes ADD COLUMN vat_rate numeric(5,2) NOT NULL DEFAULT 0 CHECK (vat_rate >= 0 AND vat_rate <= 100);
ALTER TABLE quotes ADD COLUMN vat_amount numeric(12,2) NOT NULL DEFAULT 0 CHECK (vat_amount >= 0);
ALTER TABLE quotes ADD COLUMN total_incl numeric(12,2) NOT NULL DEFAULT 0 CHECK (total_incl >= 0);
UPDATE quotes SET total_incl=total_amount;
