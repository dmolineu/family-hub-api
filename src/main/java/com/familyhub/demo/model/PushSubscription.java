package com.familyhub.demo.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A browser or installed PWA push subscription belonging to a family (and optionally one member). */
@Entity
@Table(name = "push_subscription")
@Getter
@Setter
public class PushSubscription {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private FamilyMember member;

    @NotBlank
    @Column(nullable = false, unique = true, columnDefinition = "TEXT")
    private String endpoint;

    @NotBlank
    @Column(nullable = false, length = 512)
    private String p256dh;

    @NotBlank
    @Column(nullable = false, length = 255)
    private String auth;

    @Column(name = "device_label", length = 120)
    private String deviceLabel;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;
}
