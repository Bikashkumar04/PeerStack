package com.peerstack.connection;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface ConnectionRepository extends JpaRepository<Connection, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Connection c where (c.requesterId = :first and c.recipientId = :second)
                or (c.requesterId = :second and c.recipientId = :first)
            """)
    Optional<Connection> lockPair(UUID first, UUID second);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Connection c where c.id = :id
                and (c.requesterId = :member or c.recipientId = :member)
            """)
    Optional<Connection> lockForMember(UUID id, UUID member);

    Slice<Connection> findByRecipientIdAndStatus(UUID member, Connection.Status status, Pageable page);
    Slice<Connection> findByRequesterIdAndStatus(UUID member, Connection.Status status, Pageable page);

    @Query("""
            select c from Connection c where c.status = :status
                and (c.requesterId = :member or c.recipientId = :member)
            """)
    Slice<Connection> findForMember(UUID member, Connection.Status status, Pageable page);
}
