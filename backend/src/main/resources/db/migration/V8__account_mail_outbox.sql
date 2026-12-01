CREATE TABLE account_mail_outbox (
    id uuid PRIMARY KEY,
    challenge_digest varchar(64) NOT NULL UNIQUE REFERENCES verification_challenges(digest) ON DELETE CASCADE,
    failures integer NOT NULL DEFAULT 0 CHECK (failures BETWEEN 0 AND 4),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    lease_id uuid,
    leased_until timestamptz
);

CREATE INDEX account_mail_due ON account_mail_outbox (next_attempt_at, id);
CREATE INDEX verification_challenges_expiry ON verification_challenges (expires_at);
