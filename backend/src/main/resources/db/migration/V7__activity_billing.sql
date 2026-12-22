-- Journal de toutes les actions. organization_id est vide pour les actions d'un particulier sans lien avec un artisan.
CREATE TABLE activity_log (
    id bigserial PRIMARY KEY,
    organization_id uuid REFERENCES organizations(id) ON DELETE CASCADE,
    actor_type varchar(10) NOT NULL CHECK(actor_type IN ('PRO','CLIENT','SYSTEM')),
    user_id uuid,
    client_id uuid,
    booking_id uuid,
    feature varchar(40) NOT NULL,
    action varchar(160) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX activity_log_org_idx ON activity_log(organization_id,created_at DESC);
CREATE INDEX activity_log_time_idx ON activity_log(created_at DESC);

-- Reprise de l'ancien journal.
INSERT INTO activity_log(organization_id,actor_type,user_id,feature,action,created_at)
SELECT organization_id,'PRO',actor_user_id,
    CASE WHEN action IN ('REGISTER','LOGIN') THEN 'ACCOUNT' WHEN action LIKE 'BOOKING%' THEN 'BOOKING' WHEN action LIKE 'QUOTE%' THEN 'QUOTES'
         WHEN action LIKE 'TEAM%' THEN 'TEAM' WHEN action LIKE 'HANDOVER%' THEN 'HANDOVER_REPORTS' WHEN action='FILE_DOWNLOAD' THEN 'FILES' ELSE 'ADMIN' END,
    action,created_at FROM audit_logs;

ALTER TABLE users ADD COLUMN platform_admin boolean NOT NULL DEFAULT false;
ALTER TABLE organizations
    ADD COLUMN stripe_customer_id varchar(80) UNIQUE,
    ADD COLUMN stripe_subscription_id varchar(80),
    ADD COLUMN subscription_status varchar(30),
    ADD COLUMN subscription_period_end timestamptz;
