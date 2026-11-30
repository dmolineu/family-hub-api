package com.familyhub.demo.dto;

import com.familyhub.demo.model.GameSession;

import java.time.Instant;
import java.util.UUID;

/** A game session: whose, how long, what it cost, and when it ends. */
public record GameSessionResponse(UUID id, UUID memberId, String memberName, int minutes, int points, String game,
                                  Instant startedAt, Instant endsAt) {

    /** Maps a stored session. */
    public static GameSessionResponse toDto(GameSession s) {
        return new GameSessionResponse(s.getId(), s.getMember().getId(), s.getMember().getName(), s.getMinutes(),
                s.getPoints(), s.getGame(), s.getStartedAt(), s.getEndsAt());
    }
}
