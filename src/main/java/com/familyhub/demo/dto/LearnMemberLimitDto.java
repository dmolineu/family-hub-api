package com.familyhub.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** A kid's own daily Learn limit, in place of the family's. */
public record LearnMemberLimitDto(
        @NotNull(message = "Choose whose limit this is") UUID memberId,
        @Min(value = 1, message = "A daily limit is 1 to 600 minutes")
        @Max(value = 600, message = "A daily limit is 1 to 600 minutes")
        int dailyMinutes
) {
}
