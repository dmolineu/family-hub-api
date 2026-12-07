package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** The member who submitted a point request taking it back. */
public record PointRequestCancelRequest(
        @NotNull(message = "Member is required")
        UUID memberId
) {}
