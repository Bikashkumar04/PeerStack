CREATE TABLE chat_messages (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    connection_id uuid NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    sender_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    client_id uuid NOT NULL,
    body text NOT NULL CHECK (char_length(body) BETWEEN 1 AND 2000),
    sent_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (connection_id, id),
    UNIQUE (connection_id, sender_id, client_id)
);

CREATE INDEX chat_messages_sender_rate ON chat_messages (connection_id, sender_id, sent_at DESC);

CREATE TABLE chat_receipts (
    connection_id uuid NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    reader_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    message_id bigint NOT NULL,
    PRIMARY KEY (connection_id, reader_id),
    FOREIGN KEY (connection_id, message_id) REFERENCES chat_messages(connection_id, id) ON DELETE CASCADE
);
