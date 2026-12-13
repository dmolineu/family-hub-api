package com.familyhub.demo.dto;

import com.familyhub.demo.model.LearnMemberLimit;
import com.familyhub.demo.model.LearnSettings;

import java.util.List;

/** How the family runs Learn; anyone may read it (the Learn screen shows the limits). */
public record LearnSettingsResponse(
        boolean enabled,
        boolean costsPoints,
        int pointsPerBlock,
        int blockMinutes,
        boolean dailyCapEnabled,
        int dailyCapMinutes,
        List<LearnMemberLimitDto> memberLimits
) {
    /** Maps stored (or default) settings and the kids' own limits. */
    public static LearnSettingsResponse toDto(LearnSettings s, List<LearnMemberLimit> limits) {
        return new LearnSettingsResponse(s.isEnabled(), s.isCostsPoints(), s.getPointsPerBlock(),
                s.getBlockMinutes(), s.isDailyCapEnabled(), s.getDailyCapMinutes(),
                limits.stream().map(l -> new LearnMemberLimitDto(l.getMemberId(), l.getDailyMinutes())).toList());
    }
}
