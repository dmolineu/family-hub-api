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
 * Time on a Learn site, counted apart from game time (user, 2026-12-13). It runs until
 * {@code endsAt}, or until someone stops it ({@code endedAt}); either way the minutes
 * started count toward the day.
 */
@Entity
@Table(name = "learn_session")
@Getter
@Setter
public class LearnSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @ManyToOne
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    /** Null once the site was removed from the list. */
    @Column(name = "site_id")
    private UUID siteId;

    @Column(name = "site_title", nullable = false, length = 60)
    private String siteTitle;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false)
    private int points;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    /** True while the time is running and nobody stopped it. */
    public boolean isActive(Instant now) {
        return endedAt == null && now.isBefore(endsAt);
    }
}
