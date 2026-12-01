package com.peerstack.chat;

import com.peerstack.profile.Profile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChatRepository {
    private static final String PARTICIPANT = """
            FROM connections c JOIN users u ON u.id = :actor
            WHERE c.id = :connection AND c.status = 'ACCEPTED' AND u.email_verified
              AND (c.requester_id = :actor OR c.recipient_id = :actor)
            """;

    private final JdbcClient jdbc;

    ChatRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean canAccess(UUID actor, UUID connection, boolean lock) {
        return jdbc.sql("SELECT c.id " + PARTICIPANT + (lock ? " FOR UPDATE OF c" : ""))
                .param("actor", actor).param("connection", connection)
                .query(UUID.class).optional().isPresent();
    }

    Profile.Card partner(UUID actor, UUID connection) {
        return jdbc.sql("""
                SELECT partner.id, coalesce(nullif(p.display_name, ''), 'PeerStack member') AS display_name,
                    coalesce(p.headline, '') AS headline, p.avatar_url
                FROM connections c
                JOIN users partner ON partner.id =
                    CASE WHEN c.requester_id = :actor THEN c.recipient_id ELSE c.requester_id END
                LEFT JOIN profiles p ON p.user_id = partner.id
                WHERE c.id = :connection
                """).param("actor", actor).param("connection", connection)
                .query((rs, row) -> new Profile.Card(rs.getObject("id", UUID.class),
                        rs.getString("display_name"), rs.getString("headline"), rs.getString("avatar_url"))).single();
    }

    long readThrough(UUID connection, UUID reader) {
        return jdbc.sql("""
                SELECT message_id FROM chat_receipts WHERE connection_id = :connection AND reader_id = :reader
                """).param("connection", connection).param("reader", reader).query(Long.class).optional().orElse(0L);
    }

    List<ChatService.Message> history(UUID connection, Long before, Long after) {
        String base = "SELECT * FROM chat_messages WHERE connection_id = :connection ";
        String window = before != null ? "AND id < :cursor ORDER BY id DESC "
                : after != null ? "AND id > :cursor ORDER BY id ASC " : "ORDER BY id DESC ";
        var statement = jdbc.sql(base + window + "LIMIT 31").param("connection", connection);
        if (before != null) statement.param("cursor", before);
        if (after != null) statement.param("cursor", after);
        return statement.query(ChatRepository::message).list();
    }

    Optional<ChatService.Message> existing(UUID actor, UUID connection, UUID clientId) {
        return jdbc.sql("""
                SELECT * FROM chat_messages WHERE connection_id = :connection AND sender_id = :actor
                    AND client_id = :clientId
                """).param("actor", actor).param("connection", connection).param("clientId", clientId)
                .query(ChatRepository::message).optional();
    }

    boolean atSendLimit(UUID actor, UUID connection) {
        return jdbc.sql("""
                SELECT count(*) >= 60 FROM chat_messages WHERE connection_id = :connection AND sender_id = :actor
                    AND sent_at > now() - interval '1 minute'
                """).param("actor", actor).param("connection", connection).query(Boolean.class).single();
    }

    ChatService.Message insert(UUID actor, UUID connection, UUID clientId, String body) {
        return jdbc.sql("""
                INSERT INTO chat_messages(connection_id, sender_id, client_id, body)
                VALUES (:connection, :actor, :clientId, :body)
                RETURNING *
                """).param("actor", actor).param("connection", connection)
                .param("clientId", clientId).param("body", body).query(ChatRepository::message).single();
    }

    boolean isIncoming(UUID actor, UUID connection, long messageId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM chat_messages
                    WHERE id = :id AND connection_id = :connection AND sender_id <> :actor)
                """).param("actor", actor).param("connection", connection).param("id", messageId)
                .query(Boolean.class).single();
    }

    boolean markRead(UUID actor, UUID connection, long messageId) {
        return jdbc.sql("""
                INSERT INTO chat_receipts(connection_id, reader_id, message_id)
                VALUES (:connection, :actor, :id)
                ON CONFLICT (connection_id, reader_id) DO UPDATE
                SET message_id = excluded.message_id
                WHERE chat_receipts.message_id < excluded.message_id
                """).param("actor", actor).param("connection", connection).param("id", messageId).update() > 0;
    }

    private static ChatService.Message message(ResultSet rs, int row) throws SQLException {
        return new ChatService.Message(Long.toString(rs.getLong("id")), rs.getObject("sender_id", UUID.class),
                rs.getObject("client_id", UUID.class), rs.getString("body"),
                rs.getObject("sent_at", OffsetDateTime.class).toInstant());
    }
}
