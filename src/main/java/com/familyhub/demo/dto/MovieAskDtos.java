package com.familyhub.demo.dto;

import com.familyhub.demo.model.MovieAsk;

import java.time.Instant;
import java.util.UUID;

/** Request and response shapes for Movie Night's "ask for a movie". */
public final class MovieAskDtos {
    private MovieAskDtos() {
    }

    /**
     * Asking for one movie found in the search.
     *
     * @param askedByMemberId who asked (the profile shown on the screen), or null
     */
    public record AskRequest(Integer tmdbId, String title, Integer year, UUID askedByMemberId) {
    }

    /** An ask as the wall shows it; status is WAITING, SENT or DECLINED. */
    public record AskResponse(UUID id, int tmdbId, String title, Integer year, UUID askedByMemberId,
                              String status, Instant createdAt, Instant decidedAt) {
        /** The response for a stored ask. */
        public static AskResponse of(MovieAsk ask) {
            return new AskResponse(ask.getId(), ask.getTmdbId(), ask.getTitle(), ask.getYear(),
                    ask.getAskedByMemberId(), ask.getStatus(), ask.getCreatedAt(), ask.getDecidedAt());
        }
    }
}
