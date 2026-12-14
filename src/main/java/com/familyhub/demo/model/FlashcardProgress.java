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
 * One member's memory of one card (FSRS state). Kept per member because decks are shared:
 * two kids on the same deck each have their own schedule. No row = a new card for them.
 */
@Entity
@Table(name = "flashcard_progress")
@Getter
@Setter
public class FlashcardProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "card_id", nullable = false)
    private UUID cardId;

    @Column(name = "deck_id", nullable = false)
    private UUID deckId;

    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    private double stability;
    private double difficulty;
    private int reps;
    private int lapses;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    /** When this member first saw the card: limits new cards per day. */
    @Column(name = "first_reviewed_at", nullable = false)
    private Instant firstReviewedAt;

    @Column(name = "last_reviewed_at", nullable = false)
    private Instant lastReviewedAt;
}
