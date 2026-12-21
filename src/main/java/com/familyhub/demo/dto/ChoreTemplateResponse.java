package com.familyhub.demo.dto;

import com.familyhub.demo.model.ChoreCadence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.DayOfWeek;
import java.util.List;
import java.util.UUID;

public record ChoreTemplateResponse(
        UUID id,
        String title,
        UUID assignedToMemberId,
        ChoreCadence cadence,
        List<DayOfWeek> daysOfWeek,
        LocalDate activeFrom,
        boolean archived,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Points a parent set (1 to 100); null for chores made before points. */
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
    public ChoreTemplateResponse(UUID id, String title, UUID assignedToMemberId, ChoreCadence cadence,
                                 List<DayOfWeek> daysOfWeek, LocalDate activeFrom, boolean archived,
                                 LocalDateTime createdAt, LocalDateTime updatedAt, Integer points) {
        this(id, title, assignedToMemberId, cadence, daysOfWeek, activeFrom, archived, createdAt, updatedAt, points,
                null, null, null);
    }

    /** The shape before points existed. */
    public ChoreTemplateResponse(UUID id, String title, UUID assignedToMemberId, ChoreCadence cadence,
                                 List<DayOfWeek> daysOfWeek, LocalDate activeFrom, boolean archived,
                                 LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, title, assignedToMemberId, cadence, daysOfWeek, activeFrom, archived, createdAt, updatedAt, null);
    }
}
