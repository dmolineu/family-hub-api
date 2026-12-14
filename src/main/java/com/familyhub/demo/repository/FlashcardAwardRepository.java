package com.familyhub.demo.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One award per member, deck and day. Written with "insert ... on conflict do nothing"
 * so two taps at once can't both pay: only the one that inserted the row awards points.
 */
public interface FlashcardAwardRepository extends Repository<com.familyhub.demo.model.FlashcardDeck, UUID> {

    /** @return 1 when this call recorded the award, 0 when it was already given today */
    @Modifying
    @Query(value = "insert into flashcard_award (member_id, deck_id, award_day, points, awarded_at) "
            + "values (:memberId, :deckId, :day, :points, :at) on conflict do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("memberId") UUID memberId, @Param("deckId") UUID deckId,
                       @Param("day") LocalDate day, @Param("points") int points, @Param("at") Instant at);

    @Query(value = "select count(*) > 0 from flashcard_award "
            + "where member_id = :memberId and deck_id = :deckId and award_day = :day", nativeQuery = true)
    boolean existsFor(@Param("memberId") UUID memberId, @Param("deckId") UUID deckId, @Param("day") LocalDate day);
}
