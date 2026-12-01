package com.familyhub.demo.dto;

import com.familyhub.demo.model.GameBestScore;

import java.time.Instant;
import java.util.UUID;

/** One line of the family leaderboard: a member's best in a game. */
public record GameScoreResponse(UUID memberId, String memberName, String game, int score, Instant achievedAt) {

    /** Maps a stored best score. */
    public static GameScoreResponse toDto(GameBestScore s) {
        return new GameScoreResponse(s.getMember().getId(), s.getMember().getName(), s.getGame(), s.getScore(),
                s.getAchievedAt());
    }
}
