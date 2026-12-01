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

/**
 * Play time a member bought: it runs until {@code endsAt}, or until they quit
 * ({@code endedAt}). A parent's session with no limit has no {@code endsAt}.
 */
@Entity
@Table(name = "game_session")
@Getter
@Setter
public class GameSession {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @ManyToOne
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false)
    private int points;

    /** The game picked first, for the log; null when none was named. */
    @Column(length = 40)
    private String game;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Null for a parent's session with no time limit. */
    @Column(name = "ends_at")
    private Instant endsAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    /** True while the time bought is running and nobody quit. */
    public boolean isActive(Instant now) {
        return endedAt == null && (endsAt == null || now.isBefore(endsAt));
    }
}
