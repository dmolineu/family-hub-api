package com.familyhub.demo.service;

import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Spaced-repetition scheduling for flashcards: FSRS-4.5 with its published default
 * weights, aiming for 90% recall when a card comes back. Pure arithmetic, no state.
 *
 * <p>Why FSRS: it adapts each card's wait to how hard that card is for that child, with
 * fewer reviews than fixed Leitner boxes. Why the default weights: a family's few hundred
 * reviews are too little to fit personal weights. Again always brings a card back a
 * minute later, so a missed card is practised again in the same sitting.
 */
@Component
public class FsrsScheduler {

    /** How well the card was remembered, as the four buttons say. */
    public enum Rating { AGAIN, HARD, GOOD, EASY }

    /** A card's memory state for one member. */
    public record State(double stability, double difficulty, int reps, int lapses) {}

    /** The new state and how long until the card is due again. */
    public record Outcome(State state, Duration interval) {}

    private static final double[] W = {
            0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031, 1.6474,
            0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755};
    private static final double DECAY = -0.5;
    private static final double FACTOR = 19.0 / 81.0;
    private static final double RETENTION = 0.9;
    private static final Duration RELEARN = Duration.ofMinutes(1);
    private static final long MAX_DAYS = 365;

    /**
     * Schedules a card after an answer.
     *
     * @param previous    the card's state, or null the first time this member sees it
     * @param rating      the answer
     * @param elapsedDays days since the last review (ignored the first time)
     * @return the new state and the wait until the card is due
     */
    public Outcome review(State previous, Rating rating, double elapsedDays) {
        int g = rating.ordinal() + 1;
        State next;
        if (previous == null || previous.reps() == 0) {
            next = new State(initialStability(g), initialDifficulty(g), 1, 0);
        } else {
            double retrievability = Math.pow(1 + FACTOR * Math.max(0, elapsedDays) / previous.stability(), DECAY);
            double difficulty = nextDifficulty(previous.difficulty(), g);
            double stability = rating == Rating.AGAIN
                    ? forgetStability(previous, retrievability)
                    : recallStability(previous, retrievability, g);
            next = new State(stability, difficulty, previous.reps() + 1,
                    previous.lapses() + (rating == Rating.AGAIN ? 1 : 0));
        }
        if (rating == Rating.AGAIN) {
            return new Outcome(next, RELEARN);
        }
        return new Outcome(next, Duration.ofDays(intervalDays(next.stability())));
    }

    private static double initialStability(int g) {
        return W[g - 1];
    }

    private static double initialDifficulty(int g) {
        return clampDifficulty(W[4] - (g - 3) * W[5]);
    }

    private static double nextDifficulty(double d, int g) {
        double moved = d - W[6] * (g - 3);
        // Mean reversion towards a "Good" first answer keeps difficulty from drifting.
        return clampDifficulty(W[7] * initialDifficulty(3) + (1 - W[7]) * moved);
    }

    private static double recallStability(State s, double r, int g) {
        double hardPenalty = g == 2 ? W[15] : 1;
        double easyBonus = g == 4 ? W[16] : 1;
        return s.stability() * (Math.exp(W[8]) * (11 - s.difficulty()) * Math.pow(s.stability(), -W[9])
                * (Math.exp(W[10] * (1 - r)) - 1) * hardPenalty * easyBonus + 1);
    }

    private static double forgetStability(State s, double r) {
        double forgotten = W[11] * Math.pow(s.difficulty(), -W[12]) * (Math.pow(s.stability() + 1, W[13]) - 1)
                * Math.exp(W[14] * (1 - r));
        return Math.min(forgotten, s.stability());
    }

    private static long intervalDays(double stability) {
        double days = stability / FACTOR * (Math.pow(RETENTION, 1 / DECAY) - 1);
        return Math.max(1, Math.min(MAX_DAYS, Math.round(days)));
    }

    private static double clampDifficulty(double d) {
        return Math.max(1, Math.min(10, d));
    }
}
