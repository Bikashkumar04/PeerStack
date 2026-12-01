CREATE TABLE auth_rate_limits (
    bucket varchar(64) PRIMARY KEY,
    window_start timestamptz NOT NULL,
    attempts integer NOT NULL
);
