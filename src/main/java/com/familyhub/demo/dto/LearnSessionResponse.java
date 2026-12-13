package com.familyhub.demo.dto;

import com.familyhub.demo.model.LearnSession;

import java.time.Instant;
import java.util.UUID;

/**
 * A Learn session: whose, which site (its address, for the wall's helper to open; null
 * once the site was removed), how long, what it cost, and when it ends.
 */
public record LearnSessionResponse(UUID id, UUID memberId, String memberName, UUID siteId, String siteTitle,
                                   String siteUrl, int minutes, int points, Instant startedAt, Instant endsAt) {
    /** Maps a stored session with its site's current address. */
    public static LearnSessionResponse toDto(LearnSession s, String siteUrl) {
        return new LearnSessionResponse(s.getId(), s.getMember().getId(), s.getMember().getName(), s.getSiteId(),
                s.getSiteTitle(), siteUrl, s.getMinutes(), s.getPoints(), s.getStartedAt(), s.getEndsAt());
    }
}
