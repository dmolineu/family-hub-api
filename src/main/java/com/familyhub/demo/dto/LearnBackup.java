package com.familyhub.demo.dto;

import com.familyhub.demo.model.LearnSiteKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * Learn in the family backup: its settings, kids' own daily limits, the sites (with who
 * sees each), and the flashcard decks with their cards and each member's progress on each
 * card, so a restore doesn't make anyone start their decks over. The session and answer
 * logs stay out, like game time: they only count today's minutes and answers.
 * {@code member} fields are member refs in the same file.
 */
public record LearnBackup(
        /** Null: the family never changed Learn's settings, so the defaults apply. */
        @Valid Settings settings,
        @Valid List<MemberLimit> memberLimits,
        /** In the order the family set. */
        @Valid List<Site> sites,
        /** Oldest first, as the app lists them. */
        @Valid List<Deck> decks
) {
    /** Learn's settings; the ranges are the database's. */
    public record Settings(
            boolean enabled,
            boolean costsPoints,
            @Min(1) @Max(100) int pointsPerBlock,
            @Min(1) @Max(60) int blockMinutes,
            boolean dailyCapEnabled,
            @Min(1) @Max(600) int dailyCapMinutes
    ) {}

    /** A kid's own daily Learn minutes, in place of the family's. */
    public record MemberLimit(
            @NotBlank String member,
            @Min(1) @Max(600) int dailyMinutes
    ) {}

    /** A site tile; {@code members} empty means everyone sees it. The address is checked again on restore. */
    public record Site(
            @NotBlank @Size(max = 60) String title,
            @NotBlank @Size(max = 500) String url,
            @Size(max = 30) String category,
            @Size(max = 16) String icon,
            @NotNull LearnSiteKind kind,
            boolean enabled,
            List<String> members
    ) {}

    /** A deck; {@code member} null means it's shared by everyone. */
    public record Deck(
            @NotBlank @Size(max = 80) String title,
            @Size(max = 40) String subject,
            String member,
            @Min(0) @Max(100) int pointsPerSession,
            @Size(max = 40) String starterKey,
            @NotNull @Valid List<Card> cards
    ) {}

    /** A card, in its deck's order, with each member's spaced-repetition state. */
    public record Card(
            @NotBlank @Size(max = 200) String front,
            @NotBlank @Size(max = 400) String back,
            @Valid List<Progress> progress
    ) {}

    /** One member's spaced-repetition state on one card. */
    public record Progress(
            @NotBlank String member,
            double stability,
            double difficulty,
            @Min(0) int reps,
            @Min(0) int lapses,
            @NotNull Instant dueAt,
            @NotNull Instant firstReviewedAt,
            @NotNull Instant lastReviewedAt
    ) {}
}
