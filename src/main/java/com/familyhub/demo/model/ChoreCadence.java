package com.familyhub.demo.model;

/** How often a chore comes round. */
public enum ChoreCadence {
    DAILY,
    WEEKLY,
    MONTHLY,
    /**
     * Comes back a set number of days ({@code repeatEveryDays}) after it was last done,
     * like a shower every 2 days; due from its start until first done. Shows with
     * today's chores on the days it is due.
     */
    AFTER_DONE,
    /**
     * Due every {@code repeatEveryDays} days counted from its start ({@code activeFrom}),
     * whenever it was last done: every other day stays on the same days even when one is
     * missed. Shows with today's chores on the days it is due.
     */
    EVERY_N_DAYS,
    /**
     * A one-off job: due from its start until it is first done, then gone for good from
     * the next day. Shows with today's chores.
     */
    ONCE;

    /** Whether the chore takes a number of days ({@code repeatEveryDays}). */
    public boolean takesAGap() {
        return this == AFTER_DONE || this == EVERY_N_DAYS;
    }
}
