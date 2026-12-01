package com.peerstack.connection;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "connections")
class Connection {
    enum Status { PENDING, ACCEPTED, DECLINED }

    @Id
    private UUID id;
    private UUID requesterId;
    private UUID recipientId;
    @Enumerated(EnumType.STRING)
    private Status status;
    private Instant updatedAt;

    protected Connection() {}

    Connection(UUID requesterId, UUID recipientId) {
        id = UUID.randomUUID();
        this.requesterId = requesterId;
        this.recipientId = recipientId;
        respond(Status.PENDING);
    }

    void respond(Status status) {
        this.status = status;
        updatedAt = Instant.now();
    }

    UUID id() { return id; }
    UUID requesterId() { return requesterId; }
    UUID recipientId() { return recipientId; }
    Status status() { return status; }
    Instant updatedAt() { return updatedAt; }

    UUID otherMember(UUID memberId) {
        return requesterId.equals(memberId) ? recipientId : requesterId;
    }
}
