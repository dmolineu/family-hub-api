package com.familyhub.demo.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.familyhub.demo.model.ChoreCadence;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.DayOfWeek;
import java.util.Set;
import java.util.List;
import java.util.UUID;

public record CreateChoreTemplateRequest(
        @NotBlank(message = "Chore title is required")
        @Size(max = 100, message = "Chore title must be 100 characters or less")
        String title,

        /** Empty or null means "anyone". One template is created per member listed. */
        @Size(max = 20, message = "A chore can be assigned to at most 20 members at once")
        List<UUID> assignedToMemberIds,

        @NotNull
        ChoreCadence cadence,

        /** WEEKLY only: the days the chore is due; empty or null means once a week. */
        Set<DayOfWeek> daysOfWeek,

        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        LocalDate activeFrom,

        /** Points the chore is worth (1 to 100). The app always asks; the API allows none. */
        @Min(value = 1, message = "Points must be between 1 and 100")
        @Max(value = 100, message = "Points must be between 1 and 100")
        Integer points,

        /** AFTER_DONE only: days from one completion until it is due again. */
        @Min(value = 1, message = "A chore can come back 1 to 60 days after it's done")
        @Max(value = 60, message = "A chore can come back 1 to 60 days after it's done")
        Integer repeatEveryDays,

        /** When in the day it is meant to be done; null for any time. */
        @JsonFormat(pattern = "HH:mm")
        LocalTime timeOfDay,

        /** One emoji shown beside the title; null or blank for none. */
        @Size(max = 16, message = "An icon is one emoji")
        String icon
) {

    /** The shape before repeat-after-done, times of day and icons. */
    public CreateChoreTemplateRequest(String title, List<UUID> assignedToMemberIds, ChoreCadence cadence,
                                      Set<DayOfWeek> daysOfWeek, LocalDate activeFrom, Integer points) {
        this(title, assignedToMemberIds, cadence, daysOfWeek, activeFrom, points, null, null, null);
    }

    /** The shape before points existed. */
    public CreateChoreTemplateRequest(String title, List<UUID> assignedToMemberIds, ChoreCadence cadence,
                                      Set<DayOfWeek> daysOfWeek, LocalDate activeFrom) {
        this(title, assignedToMemberIds, cadence, daysOfWeek, activeFrom, null);
    }
}
