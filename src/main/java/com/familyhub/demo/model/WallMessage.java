package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A short typed message the wall shows and reads aloud, until dismissed or a day old. */
@Entity
@Table(name = "wall_message")
@Getter
@Setter
public class WallMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @Column(nullable = false, length = 280)
    private String text;

    /** Optional PNG data URL from the finger-drawn note board. */
    @Column(name = "drawing_data_url", columnDefinition = "TEXT")
    private String drawingDataUrl;

    /** Who sent it, if they said; null once that member is deleted. */
    @ManyToOne
    @JoinColumn(name = "from_member_id")
    private FamilyMember fromMember;

    /** The sender's name as it was, so the message still reads right after a rename or delete. */
    @Column(name = "from_name")
    private String fromName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "dismissed_at")
    private Instant dismissedAt;
}
