ALTER TABLE organizations
    ADD COLUMN address varchar(250),
    ADD COLUMN postcode varchar(20),
    ADD COLUMN city varchar(120),
    ADD COLUMN phone varchar(40),
    ADD COLUMN contact_email varchar(320),
    ADD COLUMN siret varchar(14),
    ADD COLUMN vat_number varchar(20),
    ADD COLUMN legal_info varchar(300),
    ADD COLUMN insurance_info varchar(500),
    ADD COLUMN payment_terms varchar(500),
    ADD COLUMN quote_validity_days integer NOT NULL DEFAULT 30 CHECK (quote_validity_days BETWEEN 1 AND 365),
    ADD COLUMN vat_exempt boolean NOT NULL DEFAULT false;
ALTER TABLE customers ADD COLUMN address varchar(250);
