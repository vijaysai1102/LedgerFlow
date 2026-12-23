package com.ledgerflow.banking.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
class RefreshToken {

    enum RevocationReason { ROTATED, LOGOUT, REUSE_DETECTED, PASSWORD_CHANGED, ACCESS_CHANGED }

    @Id
    private UUID id;
    @Column(updatable = false)
    private UUID userId;
    @Column(updatable = false)
    private UUID familyId;
    @Column(updatable = false)
    private String tokenHash;
    @Column(updatable = false)
    private Instant createdAt;
    @Column(updatable = false)
    private Instant expiresAt;
    private Instant revokedAt;
    @Enumerated(EnumType.STRING)
    private RevocationReason revokedReason;

    protected RefreshToken() {
    }

    RefreshToken(UUID userId, UUID familyId, String tokenHash, Instant createdAt, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    void revoke(RevocationReason reason, Instant now) {
        revokedAt = now;
        revokedReason = reason;
    }

    boolean isRevoked() {
        return revokedAt != null;
    }

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    UUID getUserId() {
        return userId;
    }

    UUID getFamilyId() {
        return familyId;
    }
}
