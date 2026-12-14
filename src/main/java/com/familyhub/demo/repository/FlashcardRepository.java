package com.familyhub.demo.repository;

import com.familyhub.demo.model.Flashcard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Cards of a deck, in the deck's order. */
public interface FlashcardRepository extends JpaRepository<Flashcard, UUID> {
    List<Flashcard> findByDeckIdOrderBySortOrderAsc(UUID deckId);

    long countByDeckId(UUID deckId);

    @Query("select coalesce(max(c.sortOrder), -1) + 1 from Flashcard c where c.deckId = :deckId")
    int nextSortOrder(@Param("deckId") UUID deckId);

    /** Cards this member has never seen, in the deck's order. */
    @Query("select c from Flashcard c where c.deckId = :deckId and not exists "
            + "(select p from FlashcardProgress p where p.cardId = c.id and p.memberId = :memberId) "
            + "order by c.sortOrder")
    List<Flashcard> findUnseen(@Param("deckId") UUID deckId, @Param("memberId") UUID memberId);
}
