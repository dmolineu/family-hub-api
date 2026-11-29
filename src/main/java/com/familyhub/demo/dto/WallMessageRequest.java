package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A message for the wall, and optionally who it is from. */
public record WallMessageRequest(
        @NotBlank(message = "Type a message")
        @Size(max = 280, message = "Keep a message to 280 characters")
        String text,

        /** The member sending it; null when nobody says. */
        UUID fromMemberId
) {
}
