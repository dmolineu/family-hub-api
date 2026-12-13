package com.familyhub.demo.sports;

import java.time.Instant;
import java.util.List;

/**
 * A game as a provider reports it.
 *
 * @param timeTbd    the start time is a placeholder (college kick-offs and some MLB games); show "time TBA"
 * @param broadcasts TV channels, deduplicated, at most a few
 * @param detail     what to show beside the score: "Top 5th", "Final/10", "Postponed: Rain"; null before a game
 * @param clock      the game clock as the provider shows it ("3:44"), only while live and only where a
 *                   source has one; devices never count it down themselves
 * @param situation  a few short lines for the live overlay ("2 outs", "Runners on 1st and 3rd",
 *                   "Bonus: CHI"); empty where a source has none
 */
public record ProviderGame(
        String id,
        SportsLeague league,
        Instant startAt,
        boolean timeTbd,
        GameSide home,
        GameSide away,
        String venue,
        List<String> broadcasts,
        GameState state,
        String detail,
        String clock,
        List<String> situation
) {

    /** Situation lists are never null, so callers need no check. */
    public ProviderGame {
        situation = situation == null ? List.of() : List.copyOf(situation);
    }

    /** A game from a source with no clock or situation (most schedule sources). */
    public ProviderGame(String id, SportsLeague league, Instant startAt, boolean timeTbd, GameSide home,
                        GameSide away, String venue, List<String> broadcasts, GameState state, String detail) {
        this(id, league, startAt, timeTbd, home, away, venue, broadcasts, state, detail, null, List.of());
    }
}
