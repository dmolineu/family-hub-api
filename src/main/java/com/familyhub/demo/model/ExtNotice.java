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

/** A notice a home-lab script raised through the extension API, up until cleared or expired. */
@Entity
@Table(name = "ext_notice")
@Getter
@Setter
public class ExtNotice {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(nullable = false, length = 40)
    private String source;

    @Column(name = "notice_key", nullable = false, length = 40)
    private String noticeKey;

    @Column(nullable = false, length = 80)
    private String title;

    @Column(length = 280)
    private String body;

    @Column(nullable = false, length = 10)
    private String severity;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
