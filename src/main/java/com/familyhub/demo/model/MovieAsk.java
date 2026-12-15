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

/**
 * A movie someone asked for in Movie Night. A kid's ask waits here until a parent approves
 * it with their PIN (then it goes to Seerr) or declines it; a parent's goes to Seerr at once.
 */
@Entity
@Table(name = "movie_ask")
@Getter
@Setter
public class MovieAsk {
    /** Waiting for a parent. */
    public static final String WAITING = "WAITING";
    /** Sent to Seerr. */
    public static final String SENT = "SENT";
    /** A parent said no. */
    public static final String DECLINED = "DECLINED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "tmdb_id", nullable = false)
    private int tmdbId;

    @Column(nullable = false, length = 200)
    private String title;

    private Integer year;

    @Column(name = "asked_by_member_id")
    private UUID askedByMemberId;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "decided_at")
    private Instant decidedAt;
}
