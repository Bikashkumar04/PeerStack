CREATE TABLE connections (
    id uuid PRIMARY KEY,
    requester_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status varchar(16) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED')),
    updated_at timestamptz NOT NULL,
    CHECK (requester_id <> recipient_id)
);

CREATE UNIQUE INDEX connections_unique_pair
    ON connections (least(requester_id, recipient_id), greatest(requester_id, recipient_id));
CREATE INDEX connections_by_requester ON connections (requester_id, status, updated_at DESC, id DESC);
CREATE INDEX connections_by_recipient ON connections (recipient_id, status, updated_at DESC, id DESC);
