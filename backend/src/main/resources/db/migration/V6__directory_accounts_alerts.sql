ALTER TABLE users ADD COLUMN disabled_at timestamptz;

ALTER TABLE organizations
    ADD COLUMN directory_listed boolean NOT NULL DEFAULT false,
    ADD COLUMN base_address varchar(300),
    ADD COLUMN latitude double precision CHECK (latitude BETWEEN -90 AND 90),
    ADD COLUMN longitude double precision CHECK (longitude BETWEEN -180 AND 180),
    ADD COLUMN service_radius_km integer NOT NULL DEFAULT 20 CHECK (service_radius_km BETWEEN 1 AND 200),
    ADD COLUMN notify_email boolean NOT NULL DEFAULT true,
    ADD COLUMN notify_push boolean NOT NULL DEFAULT true,
    ADD COLUMN notify_sms boolean NOT NULL DEFAULT false,
    ADD COLUMN notify_client_sms boolean NOT NULL DEFAULT false,
    ADD COLUMN sms_phone varchar(40),
    ADD COLUMN calendar_feed_token char(64) UNIQUE;

CREATE TABLE organization_trades (
    organization_id uuid NOT NULL REFERENCES organizations(id),
    trade varchar(40) NOT NULL,
    PRIMARY KEY (organization_id,trade)
);
CREATE INDEX organization_trades_trade_idx ON organization_trades(trade);

CREATE TABLE client_accounts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email varchar(320) NOT NULL UNIQUE,
    password_hash varchar(100) NOT NULL,
    name varchar(160) NOT NULL,
    phone varchar(40),
    address varchar(250),
    postcode varchar(20),
    city varchar(120),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE client_sessions (
    token_hash char(64) PRIMARY KEY,
    client_id uuid NOT NULL REFERENCES client_accounts(id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL
);

ALTER TABLE bookings
    ADD COLUMN client_id uuid REFERENCES client_accounts(id) ON DELETE SET NULL,
    ADD COLUMN reminded_at timestamptz;
CREATE INDEX bookings_client_idx ON bookings(client_id,starts_at);
ALTER TABLE bookings ADD CONSTRAINT bookings_org_id_unique UNIQUE (organization_id,id);
-- PROPOSED : l'artisan a proposé un autre créneau, qui reste réservé jusqu'à la réponse du client.
ALTER TABLE bookings DROP CONSTRAINT bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check CHECK (status IN ('PENDING','PROPOSED','ACCEPTED','REFUSED','CANCELLED','EXPIRED'));
DO $$
DECLARE exclusion text;
BEGIN
    SELECT conname INTO exclusion FROM pg_constraint WHERE conrelid='bookings'::regclass AND contype='x';
    EXECUTE format('ALTER TABLE bookings DROP CONSTRAINT %I', exclusion);
END $$;
ALTER TABLE bookings ADD CONSTRAINT bookings_no_overlap
    EXCLUDE USING gist (organization_id WITH =, tstzrange(starts_at,ends_at) WITH &&) WHERE (status IN ('PENDING','PROPOSED','ACCEPTED'));

CREATE TABLE booking_photos (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL,
    booking_id uuid NOT NULL,
    storage_path text NOT NULL,
    FOREIGN KEY (organization_id,booking_id) REFERENCES bookings(organization_id,id)
);
CREATE INDEX booking_photos_booking_idx ON booking_photos(organization_id,booking_id);

CREATE TABLE reviews (
    booking_id uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    rating integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment varchar(1000),
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id,booking_id) REFERENCES bookings(organization_id,id)
);
CREATE INDEX reviews_org_idx ON reviews(organization_id,created_at DESC);

ALTER TABLE notification_outbox
    ADD COLUMN channel varchar(10) NOT NULL DEFAULT 'EMAIL' CHECK (channel IN ('EMAIL','SMS','PUSH'));
ALTER TABLE notification_outbox ALTER COLUMN recipient TYPE varchar(1000);

CREATE TABLE push_subscriptions (
    endpoint varchar(1000) PRIMARY KEY,
    organization_id uuid NOT NULL,
    user_id uuid NOT NULL,
    FOREIGN KEY (organization_id,user_id) REFERENCES users(organization_id,id)
);

CREATE TABLE app_secrets (name varchar(40) PRIMARY KEY, value text NOT NULL);

CREATE TABLE calendar_connections (
    organization_id uuid NOT NULL REFERENCES organizations(id),
    provider varchar(10) NOT NULL CHECK (provider IN ('google','microsoft')),
    refresh_token text NOT NULL,
    last_error varchar(200),
    connected_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (organization_id,provider)
);
CREATE TABLE calendar_events (
    booking_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    provider varchar(10) NOT NULL,
    external_id varchar(1024) NOT NULL,
    PRIMARY KEY (booking_id,provider)
);
