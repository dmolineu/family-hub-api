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

/** A flashcard deck: shared by the family, or one member's own (memberId set). */
@Entity
@Table(name = "flashcard_deck")
@Getter
@Setter
public class FlashcardDeck {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @Column(nullable = false, length = 80)
    private String title;

    @Column(length = 40)
    private String subject;

    /** Null when the deck is for everyone. */
    @Column(name = "member_id")
    private UUID memberId;

    /** Points for finishing the day's due cards, once a day. */
    @Column(name = "points_per_session", nullable = false)
    private int pointsPerSession = 5;

    @Column(name = "starter_key", length = 40)
    private String starterKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** True when this member practises this deck. */
    public boolean isFor(UUID member) {
        return memberId == null || memberId.equals(member);
    }
}
