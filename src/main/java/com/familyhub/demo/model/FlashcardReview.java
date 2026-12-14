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

/** One answer to one card: counts the day's reviews and Learn minutes. */
@Entity
@Table(name = "flashcard_review")
@Getter
@Setter
public class FlashcardReview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "deck_id", nullable = false)
    private UUID deckId;

    /** Null once the card was deleted; the review still counts for the day. */
    @Column(name = "card_id")
    private UUID cardId;

    @Column(nullable = false, length = 5)
    private String rating;

    @Column(name = "elapsed_ms", nullable = false)
    private int elapsedMs;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt;
}
