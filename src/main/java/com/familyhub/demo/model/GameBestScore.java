package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A member's best score in one game; a lower score never replaces it. */
@Entity
@Table(name = "game_best_score",
        uniqueConstraints = @UniqueConstraint(name = "uq_game_best_score_member_game", columnNames = {"member_id", "game"}))
@Getter
@Setter
public class GameBestScore {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @ManyToOne
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    /** The game's id in the app's catalog, such as {@code fruit-chop}. */
    @Column(nullable = false, length = 40)
    private String game;

    @Column(nullable = false)
    private int score;

    @Column(name = "achieved_at", nullable = false)
    private Instant achievedAt;
}
