package com.familyhub.demo.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.familyhub.demo.model.ChoreCadence;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.util.Set;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record UpdateChoreTemplateRequest(
        @Size(max = 100, message = "Chore title must be 100 characters or less")
        String title,

        UUID assignedToMemberId,

        ChoreCadence cadence,

        /** Null leaves the days unchanged; an empty set clears them. */
        Set<DayOfWeek> daysOfWeek,

        @JsonFormat(pattern = "yyyy-MM-dd")
        LocalDate activeFrom,

        Boolean archived,

        /** Null leaves the points unchanged. */
        @Min(value = 1, message = "Points must be between 1 and 100")
        @Max(value = 100, message = "Points must be between 1 and 100")
        Integer points,

        /** Null leaves the gap unchanged; AFTER_DONE only. */
        @Min(value = 1, message = "A chore can come back 1 to 60 days after it's done")
        @Max(value = 60, message = "A chore can come back 1 to 60 days after it's done")
        Integer repeatEveryDays,

        /** Null leaves the time unchanged; see {@code clearTimeOfDay}. */
        @JsonFormat(pattern = "HH:mm")
        LocalTime timeOfDay,

        /** True makes the chore an any-time chore again. */
        Boolean clearTimeOfDay,

        /** Null leaves the icon unchanged; blank removes it. */
        @Size(max = 16, message = "An icon is one emoji")
        String icon
) {

    /** The shape before repeat-after-done, times of day and icons. */
    public UpdateChoreTemplateRequest(String title, UUID assignedToMemberId, ChoreCadence cadence,
                                      Set<DayOfWeek> daysOfWeek, LocalDate activeFrom, Boolean archived,
                                      Integer points) {
        this(title, assignedToMemberId, cadence, daysOfWeek, activeFrom, archived, points, null, null, null, null);
    }

    /** The shape before points existed. */
    public UpdateChoreTemplateRequest(String title, UUID assignedToMemberId, ChoreCadence cadence,
                                      Set<DayOfWeek> daysOfWeek, LocalDate activeFrom, Boolean archived) {
        this(title, assignedToMemberId, cadence, daysOfWeek, activeFrom, archived, null);
    }
}
