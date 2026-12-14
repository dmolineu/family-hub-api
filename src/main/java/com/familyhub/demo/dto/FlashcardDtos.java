package com.familyhub.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Requests and responses of the flashcards API (Learn → Flashcards). */
public final class FlashcardDtos {

    private FlashcardDtos() {
    }

    /** A starter deck on offer. */
    public record StarterResponse(String key, String title, String subject, int cardCount) {}

    /** Adds a starter deck, shared or for one member. */
    public record StarterRequest(@NotBlank String key, UUID memberId) {}

    /** One card's two sides. */
    public record CardRequest(@NotBlank @Size(max = 200) String front, @NotBlank @Size(max = 400) String back) {}

    /** A new deck with its first cards. */
    public record DeckCreateRequest(@NotBlank @Size(max = 80) String title, @Size(max = 40) String subject,
                                    UUID memberId, @Min(0) @Max(100) Integer pointsPerSession,
                                    @Size(max = 500) List<@Valid CardRequest> cards) {}

    /** A deck's details (not its cards). memberId null makes it shared. */
    public record DeckUpdateRequest(@NotBlank @Size(max = 80) String title, @Size(max = 40) String subject,
                                    UUID memberId, @Min(0) @Max(100) Integer pointsPerSession) {}

    /**
     * A deck as listed. The counts are for the member asked about (zero without one):
     * cards due now, new cards still allowed today, answers today, and whether today's
     * points were already given.
     */
    public record DeckResponse(UUID id, String title, String subject, UUID memberId, int pointsPerSession,
                               String starterKey, int cardCount, int dueCount, int newCount,
                               int reviewedToday, boolean awardedToday) {}

    /** A card as listed or practised. */
    public record CardResponse(UUID id, String front, String back) {}

    /** One answer: who, how well (AGAIN, HARD, GOOD or EASY) and how long the card was up. */
    public record ReviewRequest(UUID memberId, @NotBlank String rating, @Min(0) Integer elapsedMs) {}

    /** After an answer: when the card is due, what's left today and any points earned. */
    public record ReviewResponse(Instant dueAt, int queueLeft, int reviewedToday, int pointsAwarded) {}
}
