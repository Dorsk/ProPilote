ALTER TABLE organizations ADD COLUMN logo_path varchar(300);
-- Exemplaire figé à l'envoi : il ne change plus si le client ou l'entreprise sont modifiés.
ALTER TABLE quotes ADD COLUMN sent_pdf bytea, ADD COLUMN sent_at timestamptz;
