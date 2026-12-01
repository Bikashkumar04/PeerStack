package com.peerstack.chat;

import com.peerstack.profile.Profile;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
public class ChatService {
    public record Message(String id, UUID senderId, UUID clientId, String body, Instant sentAt) {}
    public record History(Profile.Card partner, List<Message> items, boolean hasMore,
            String myReadThrough, String partnerReadThrough) {}
    public record Changed(UUID connectionId) {}

    private final ChatRepository chats;
    private final ApplicationEventPublisher events;

    ChatService(ChatRepository chats, ApplicationEventPublisher events) {
        this.chats = chats;
        this.events = events;
    }

    public boolean canAccess(UUID actor, UUID connection) {
        return chats.canAccess(actor, connection, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public History history(UUID actor, UUID connection, Long before, Long after) {
        requireAccess(actor, connection, false);
        if ((before != null && (before < 1 || after != null)) || (after != null && after < 0)) {
            throw new ResponseStatusException(BAD_REQUEST, "Use a valid before or after cursor.");
        }
        var partner = chats.partner(actor, connection);
        var rows = chats.history(connection, before, after);
        var items = rows.subList(0, Math.min(30, rows.size()));
        return new History(partner, after == null ? List.copyOf(items.reversed()) : List.copyOf(items),
                rows.size() > 30, Long.toString(chats.readThrough(connection, actor)),
                Long.toString(chats.readThrough(connection, partner.userId())));
    }

    @Transactional
    public Message send(UUID actor, UUID connection, UUID clientId, String body) {
        // Serialize sends per connection so IDs follow commit order for incremental history.
        requireAccess(actor, connection, true);
        String trimmed = body.strip();
        if (trimmed.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Write a message first.");
        var existing = chats.existing(actor, connection, clientId);
        if (existing.isPresent()) {
            if (!existing.get().body().equals(trimmed)) {
                throw new ResponseStatusException(CONFLICT, "This message ID was already used.");
            }
            return existing.get();
        }
        if (chats.atSendLimit(actor, connection)) {
            throw new ResponseStatusException(TOO_MANY_REQUESTS, "Wait a moment before sending more messages.");
        }
        var message = chats.insert(actor, connection, clientId, trimmed);
        events.publishEvent(new Changed(connection));
        return message;
    }

    @Transactional
    public String markRead(UUID actor, UUID connection, long messageId) {
        requireAccess(actor, connection, true);
        if (!chats.isIncoming(actor, connection, messageId)) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose an incoming message in this conversation.");
        }
        if (chats.markRead(actor, connection, messageId)) {
            events.publishEvent(new Changed(connection));
        }
        return Long.toString(chats.readThrough(connection, actor));
    }

    private void requireAccess(UUID actor, UUID connection, boolean lock) {
        if (!chats.canAccess(actor, connection, lock)) {
            throw new ResponseStatusException(NOT_FOUND, "Conversation unavailable.");
        }
    }
}
