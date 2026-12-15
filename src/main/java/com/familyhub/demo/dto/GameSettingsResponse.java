package com.familyhub.demo.dto;

import com.familyhub.demo.model.GameSettings;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalTime;

/** How the family sells play time; anyone may read it (the Games screen shows prices and limits). */
public record GameSettingsResponse(
        boolean enabled,
        int pointsPerBlock,
        int blockMinutes,
        boolean allowedHoursEnabled,
        @JsonFormat(pattern = "HH:mm") LocalTime allowedFrom,
        @JsonFormat(pattern = "HH:mm") LocalTime allowedUntil,
        boolean dailyCapEnabled,
        Integer dailyCapMinutes,
        boolean choresFirst,
        boolean pinToStart,
        int maxPointsPerSession,
        boolean addTimeEnabled
) {
    /** Maps stored (or default) settings. */
    public static GameSettingsResponse toDto(GameSettings s) {
        return new GameSettingsResponse(s.isEnabled(), s.getPointsPerBlock(), s.getBlockMinutes(),
                s.isAllowedHoursEnabled(), s.getAllowedFrom(), s.getAllowedUntil(), s.isDailyCapEnabled(),
                s.getDailyCapMinutes(), s.isChoresFirst(), s.isPinToStart(),
                s.getMaxPointsPerSession(), s.isAddTimeEnabled());
    }
}
