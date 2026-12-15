package com.familyhub.demo.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;
import java.util.UUID;

/**
 * A parent changing the game settings with their own PIN. Each field left out keeps
 * its value, so a screen can change one switch at a time.
 */
public record GameSettingsRequest(
        @NotNull(message = "Choose which parent this is") UUID approverMemberId,
        @NotBlank(message = "Enter your PIN") String pin,
        Boolean enabled,
        @Min(value = 1, message = "A block costs 1 to 100 points") @Max(value = 100, message = "A block costs 1 to 100 points")
        Integer pointsPerBlock,
        @Min(value = 1, message = "A block is 1 to 60 minutes") @Max(value = 60, message = "A block is 1 to 60 minutes")
        Integer blockMinutes,
        Boolean allowedHoursEnabled,
        @JsonFormat(pattern = "HH:mm") LocalTime allowedFrom,
        @JsonFormat(pattern = "HH:mm") LocalTime allowedUntil,
        Boolean dailyCapEnabled,
        @Min(value = 1, message = "A daily limit is 1 to 600 minutes") @Max(value = 600, message = "A daily limit is 1 to 600 minutes")
        Integer dailyCapMinutes,
        Boolean choresFirst,
        Boolean pinToStart,
        @Min(value = 1, message = "A session costs at most 1 to 1,000 points")
        @Max(value = 1000, message = "A session costs at most 1 to 1,000 points")
        Integer maxPointsPerSession,
        Boolean addTimeEnabled
) {
}
