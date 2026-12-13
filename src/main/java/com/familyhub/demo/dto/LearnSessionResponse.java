package com.familyhub.demo.dto;

import com.familyhub.demo.model.LearnSession;

import java.time.Instant;
import java.util.UUID;

/** A Learn session: whose, which site, how long, what it cost, and when it ends. */
public record LearnSessionResponse(UUID id, UUID memberId, String memberName, UUID siteId, String siteTitle,
                                   int minutes, int points, Instant startedAt, Instant endsAt) {
    /** Maps a stored session. */
    public static LearnSessionResponse toDto(LearnSession s) {
        return new LearnSessionResponse(s.getId(), s.getMember().getId(), s.getMember().getName(), s.getSiteId(),
                s.getSiteTitle(), s.getMinutes(), s.getPoints(), s.getStartedAt(), s.getEndsAt());
    }
}
