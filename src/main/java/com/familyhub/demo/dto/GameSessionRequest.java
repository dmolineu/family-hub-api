package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Buying play time: who plays, for how long, and a parent's PIN when the family asks for one. */
public record GameSessionRequest(
        @NotNull(message = "Choose who is playing") UUID memberId,
        @NotNull(message = "Choose how long") Integer minutes,
        /** The game picked first, for the log; optional. */
        @Size(max = 40) String game,
        UUID approverMemberId,
        String pin
) {
}
