package com.familyhub.demo.model;

/** What happened, as recorded in the append-only points log: chores and, since the shop, rewards. */
public enum ChoreActivityKind {
    /** Ticked off; carries the points only when no approval was needed. */
    COMPLETED,
    /** A parent approved a kid's chore; carries the points. */
    APPROVED,
    /** A parent rejected a kid's chore, which was unticked. */
    REJECTED,
    /** Unticked before any points were granted. */
    UNCOMPLETED,
    /** Unticked after points were granted; carries the points taken back (negative). */
    REVERSED,
    /** A parent approved a reward the member asked for; carries the points spent (negative). */
    REDEEMED,
    /** A parent said no to a reward the member asked for; no points change. */
    DECLINED,
    /**
     * A parent gave or took away points by hand (a carried-over balance, a bonus, a
     * penalty); carries the change, positive or negative, and no chore.
     */
    ADJUSTED,
    /** Play time bought in the games; carries the points spent (negative), no chore. */
    GAMES,
    /** A kid submitted an ad-hoc request for points; no points change yet. */
    POINTS_REQUESTED,
    /** A parent approved a kid's point request; carries the points awarded (positive). */
    POINTS_APPROVED,
    /** A parent declined a kid's point request; no points change. */
    POINTS_DECLINED,
    /** Learn time bought when a parent made Learn cost points; carries the points spent (negative). */
    LEARN,
    /** Points for finishing a flashcard deck's due cards (once a day per deck); positive, no chore. */
    FLASHCARDS
}
