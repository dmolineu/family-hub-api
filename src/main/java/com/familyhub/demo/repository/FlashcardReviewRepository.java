package com.familyhub.demo.repository;

import com.familyhub.demo.model.FlashcardReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

/** The log of flashcard answers. */
public interface FlashcardReviewRepository extends JpaRepository<FlashcardReview, UUID> {
    long countByMemberIdAndDeckIdAndReviewedAtGreaterThanEqual(UUID memberId, UUID deckId, Instant since);

    /** Milliseconds on cards since a moment, each answer capped at a minute (a card left open). */
    @Query(value = "select coalesce(sum(least(elapsed_ms, 60000)), 0) from flashcard_review "
            + "where member_id = :memberId and reviewed_at >= :since", nativeQuery = true)
    long sumCappedElapsedMs(@Param("memberId") UUID memberId, @Param("since") Instant since);
}
