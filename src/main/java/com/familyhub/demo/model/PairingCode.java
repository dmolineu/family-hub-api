package com.familyhub.demo.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Short-lived 6-digit TV-style pairing code so a wall display can sign in via a parent's phone. */
@Entity
@Table(name = "pairing_code")
@Getter
@Setter
public class PairingCode {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(nullable = false, unique = true, length = 16)
    private String code;

    @NotBlank
    @Column(name = "device_name", nullable = false, length = 120)
    private String deviceName;

    @NotBlank
    @Column(name = "device_type", nullable = false, length = 20)
    private String deviceType;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "family_id")
    private Family family;

    /** One-time handoff token held only between parent approval and the wall's next poll. */
    @Column(name = "issued_token", columnDefinition = "TEXT")
    private String issuedToken;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;
}
