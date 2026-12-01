CREATE EXTENSION IF NOT EXISTS postgis WITH SCHEMA public;

CREATE TABLE users (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL,
    password_hash text,
    email_verified boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT normalized_email CHECK (email = lower(trim(email)) AND email <> ''),
    CONSTRAINT unique_email UNIQUE (email)
);
