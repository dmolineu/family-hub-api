package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A parent's own phone, which gets parent passes without a PIN. The secret is kept only as a hash. */
@Entity
@Table(name = "trusted_phone")
@Getter
@Setter
public class TrustedPhone {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    /** The parent whose PIN made it trusted, and the only one it can act as. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(nullable = false, length = 80)
    private String label;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;
}
