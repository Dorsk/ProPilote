-- Adresses mises en copie des devis envoyés par e-mail.
ALTER TABLE organizations ADD COLUMN owner_email varchar(320), ADD COLUMN billing_email varchar(320);
