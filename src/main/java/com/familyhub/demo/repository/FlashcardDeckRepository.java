package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FlashcardDeck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Flashcard decks, oldest first. */
public interface FlashcardDeckRepository extends JpaRepository<FlashcardDeck, UUID> {
    List<FlashcardDeck> findByFamilyOrderByCreatedAtAsc(Family family);

    Optional<FlashcardDeck> findByIdAndFamily(UUID id, Family family);
}
