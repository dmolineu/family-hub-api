package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A message for the wall, and optionally who it is from. */
public record WallMessageRequest(
        @Size(max = 280, message = "Keep a message to 280 characters")
        String text,

        /** The member sending it; null when nobody says. */
        UUID fromMemberId,

        /** Optional PNG data URL from the finger-drawn note board. */
        String drawingDataUrl
) {
    /** Backward-compatible 2-arg constructor. */
    public WallMessageRequest(String text, UUID fromMemberId) {
        this(text, fromMemberId, null);
    }
}
