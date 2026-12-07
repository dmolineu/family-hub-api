package com.familyhub.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A member asking for points for a task outside recurring chores. */
public record PointRequestCreateRequest(
        @NotNull(message = "Member is required")
        UUID memberId,
        @Min(value = 1, message = "Points must be at least 1")
        @Max(value = 10_000, message = "Points must be at most 10,000")
        int points,
        @NotBlank(message = "Tell your parent what you did")
        @Size(max = 100, message = "Keep it under 100 characters")
        String reason
) {}
