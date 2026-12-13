package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Starting time on a Learn site; a parent's own session carries that parent's PIN. */
public record LearnSessionRequest(
        @NotNull(message = "Choose who is learning") UUID memberId,
        @NotNull(message = "Choose a site") UUID siteId,
        @NotNull(message = "Choose how long") Integer minutes,
        String pin
) {
}
