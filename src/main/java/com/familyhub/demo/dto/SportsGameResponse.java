package com.familyhub.demo.dto;

import com.familyhub.demo.sports.GameState;
import com.familyhub.demo.sports.SportsLeague;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A followed team's game for the calendar, the Sports page and the live overlay. Read-only: games are never
 * written to Google Calendar.
 *
 * @param color      the first followed team's colour in this game; null for neutral
 * @param memberIds  fans of the followed teams in this game, whose lanes show it
 * @param hideScores some followed team in this game hides its scores; devices show
 *                   "Score hidden" until someone taps to reveal it there
 * @param clock      the provider's game clock while live; null where the source has none
 * @param situation  short lines for the overlay ("2 outs", "Bonus: CHI"); empty for none
 * @param finalAt    when the server first saw the game final; the overlay's "Final" card lingers from here
 * @param recordSeason the season whose win-loss record this game counts toward, named for the year it
 *                   starts; null when it does not count (a playoff game, say)
 * @param updatedAt  when the game was last read from its source, so a device can say how fresh it is
 */
public record SportsGameResponse(
        UUID id,
        String providerGameId,
        SportsLeague league,
        Instant startAt,
        boolean timeTbd,
        Side home,
        Side away,
        String venue,
        List<String> broadcasts,
        GameState state,
        String detail,
        List<UUID> followedTeamIds,
        String color,
        List<UUID> memberIds,
        boolean hideScores,
        String clock,
        List<String> situation,
        Instant finalAt,
        Integer recordSeason,
        Instant updatedAt
) {

    /** One side of the game; the logo only for a followed team. */
    public record Side(String teamId, String name, String abbreviation, Integer score, String logoUrl) {
    }
}
