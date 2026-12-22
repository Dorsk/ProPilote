CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE organizations
    ADD COLUMN booking_slug varchar(80) UNIQUE,
    ADD COLUMN booking_enabled boolean NOT NULL DEFAULT false,
    ADD COLUMN booking_trade varchar(60),
    ADD COLUMN slot_minutes integer NOT NULL DEFAULT 60 CHECK (slot_minutes BETWEEN 15 AND 480),
    ADD COLUMN min_notice_hours integer NOT NULL DEFAULT 24 CHECK (min_notice_hours BETWEEN 0 AND 720);

ALTER TABLE appointments ADD COLUMN address varchar(400);
ALTER TABLE appointments ADD CONSTRAINT appointments_org_id_unique UNIQUE (organization_id,id);

CREATE TABLE availability_rules (
    organization_id uuid NOT NULL REFERENCES organizations(id),
    weekday integer NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    start_time time NOT NULL,
    end_time time NOT NULL,
    PRIMARY KEY (organization_id,weekday,start_time),
    CHECK (end_time > start_time)
);

CREATE TABLE availability_exceptions (
    organization_id uuid NOT NULL REFERENCES organizations(id),
    closed_on date NOT NULL,
    PRIMARY KEY (organization_id,closed_on)
);

CREATE TABLE bookings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations(id),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','REFUSED','CANCELLED','EXPIRED')),
    name varchar(160) NOT NULL,
    email varchar(320) NOT NULL,
    phone varchar(40) NOT NULL,
    address varchar(250) NOT NULL,
    postcode varchar(20) NOT NULL,
    city varchar(120) NOT NULL,
    access_notes varchar(300),
    description varchar(1000) NOT NULL,
    token_hash char(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    appointment_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at),
    FOREIGN KEY (organization_id,appointment_id) REFERENCES appointments(organization_id,id),
    -- Deux demandes actives ne peuvent pas se chevaucher, même en cas d'envois simultanés.
    EXCLUDE USING gist (organization_id WITH =, tstzrange(starts_at,ends_at) WITH &&) WHERE (status IN ('PENDING','ACCEPTED'))
);
CREATE INDEX bookings_org_idx ON bookings(organization_id,status,starts_at);

CREATE TABLE notification_outbox (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations(id),
    recipient varchar(320) NOT NULL,
    subject varchar(200) NOT NULL,
    body text NOT NULL,
    calendar text,
    created_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz,
    attempts integer NOT NULL DEFAULT 0
);
CREATE INDEX notification_outbox_pending_idx ON notification_outbox(created_at) WHERE sent_at IS NULL;
