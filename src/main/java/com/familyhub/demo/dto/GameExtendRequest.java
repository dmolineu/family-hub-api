package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Adding time to a game session when (or before) it runs out (user, 2026-12-14). A kid
 * pays with their own points and needs no PIN; with a parent's PIN the time is free (a
 * kid's gift, or the parent's own game, which always needs it).
 *
 * @param minutes          how much to add, at most an hour
 * @param approverMemberId the parent whose PIN this is; left out when a kid pays
 * @param pin              that parent's PIN or unlock pass
 */
public record GameExtendRequest(
        @NotNull(message = "Choose how long") Integer minutes,
        UUID approverMemberId,
        String pin
) {

    /** True when the request carries a parent's PIN, which makes the time free. */
    public boolean hasParentPin() {
        return approverMemberId != null && pin != null && !pin.isBlank();
    }
}
