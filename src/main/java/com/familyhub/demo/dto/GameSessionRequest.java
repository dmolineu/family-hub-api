package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Buying play time: who plays, for how long (or, for a parent only, with no limit), and a
 * parent's PIN when the family asks for one.
 */
public record GameSessionRequest(
        @NotNull(message = "Choose who is playing") UUID memberId,
        /** How long; left out when {@code unlimited}. */
        Integer minutes,
        /** The game picked first, for the log; optional. */
        @Size(max = 40) String game,
        UUID approverMemberId,
        String pin,
        /** A parent playing until someone stops it (user, 2026-12-01). */
        Boolean unlimited
) {

    /** True for a session with no time limit. */
    public boolean isUnlimited() {
        return Boolean.TRUE.equals(unlimited);
    }
}
