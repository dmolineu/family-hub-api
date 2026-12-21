package com.familyhub.demo.dto;

import com.familyhub.demo.model.ChoreCadence;
import com.familyhub.demo.model.ChoreCompletionStatus;

import java.time.LocalDateTime;
import java.time.LocalTime;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.DayOfWeek;
import java.util.List;
import java.util.UUID;

public record ChoreBoardItemResponse(
        UUID templateId,
        String title,
        ChoreCadence cadence,
        List<DayOfWeek> daysOfWeek,
        UUID assignedToMemberId,
        boolean completed,
        LocalDateTime completedAt,
        UUID completedByMemberId,
        /** PENDING while a kid's chore waits for a parent, APPROVED once it counts; null if not done. */
        ChoreCompletionStatus status,
        /** The chore's points; null for a chore made before points existed. */
        Integer points,
        /** AFTER_DONE: days from one completion until it is due again; EVERY_N_DAYS: days apart. */
        Integer repeatEveryDays,
        /** When in the day it is meant to be done; null for any time. */
        @JsonFormat(pattern = "HH:mm")
        LocalTime timeOfDay,
        /** One emoji, or null. */
        String icon
) {

    /** The shape before repeat-after-done, times of day and icons. */
    public ChoreBoardItemResponse(UUID templateId, String title, ChoreCadence cadence, List<DayOfWeek> daysOfWeek,
                                  UUID assignedToMemberId, boolean completed, LocalDateTime completedAt,
                                  UUID completedByMemberId, ChoreCompletionStatus status, Integer points) {
        this(templateId, title, cadence, daysOfWeek, assignedToMemberId, completed, completedAt, completedByMemberId,
                status, points, null, null, null);
    }

    /** The shape before approvals: done chores count as approved, no points. */
    public ChoreBoardItemResponse(UUID templateId, String title, ChoreCadence cadence, List<DayOfWeek> daysOfWeek,
                                  UUID assignedToMemberId, boolean completed, LocalDateTime completedAt,
                                  UUID completedByMemberId) {
        this(templateId, title, cadence, daysOfWeek, assignedToMemberId, completed, completedAt,
                completedByMemberId, completed ? ChoreCompletionStatus.APPROVED : null, null);
    }
}
