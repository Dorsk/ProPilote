CREATE TABLE stored_files (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations(id),
    uploaded_by uuid NOT NULL,
    storage_path text NOT NULL,
    mime_type varchar(40) NOT NULL CHECK (mime_type IN ('application/pdf','image/jpeg','image/png')),
    size_bytes bigint NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 10000000),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id,id),
    UNIQUE (organization_id,storage_path),
    FOREIGN KEY (organization_id,uploaded_by) REFERENCES users(organization_id,id)
);
CREATE INDEX stored_files_org_created_idx ON stored_files(organization_id,created_at DESC);
