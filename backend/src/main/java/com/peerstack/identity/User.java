package com.peerstack.identity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {
    @Id
    private UUID id;
    private String email;
    private String passwordHash;
    private boolean emailVerified;
    private Instant createdAt;
    private Instant updatedAt;

    protected User() {}

    public User(String email, String passwordHash, boolean verified) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.emailVerified = verified;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isEmailVerified() { return emailVerified; }

    public void verifyEmail() {
        emailVerified = true;
        updatedAt = Instant.now();
    }

    public void changePassword(String hash) {
        passwordHash = hash;
        updatedAt = Instant.now();
    }
}
