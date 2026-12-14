package com.familyhub.demo.repository;

import com.familyhub.demo.model.FlashcardProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Each member's progress per card. */
public interface FlashcardProgressRepository extends JpaRepository<FlashcardProgress, UUID> {
    Optional<FlashcardProgress> findByCardIdAndMemberId(UUID cardId, UUID memberId);

    /** Every member's progress in a deck, for the backup. */
    List<FlashcardProgress> findByDeckId(UUID deckId);

    /** Cards due by a moment, soonest first. */
    List<FlashcardProgress> findByMemberIdAndDeckIdAndDueAtLessThanEqualOrderByDueAtAsc(
            UUID memberId, UUID deckId, Instant dueBy);

    /** Cards first seen since a moment (the start of the day): new cards used today. */
    long countByMemberIdAndDeckIdAndFirstReviewedAtGreaterThanEqual(UUID memberId, UUID deckId, Instant since);
}
