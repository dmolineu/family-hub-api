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
    AFTER_DONE
}
