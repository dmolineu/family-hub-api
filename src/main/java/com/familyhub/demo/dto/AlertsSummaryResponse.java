package com.familyhub.demo.dto;

import com.familyhub.demo.model.MemberRole;

import java.util.List;
import java.util.UUID;

/** Personalized actionable alerts plus per-member daily progress rings. */
public record AlertsSummaryResponse(
        List<AlertItem> alerts,
        List<MemberProgress> memberProgress,
        int totalCount,
        int parentAttentionCount,
        int overflowAttentionCount
) {
    public record AlertItem(
            String id,
            String kind,
            String severity,
            String audience,
            String title,
            String detail,
            int count,
            String action,
            UUID memberId
    ) {}

    public record MemberProgress(
            UUID memberId,
            String name,
            String color,
            String avatarUrl,
            String hat,
            MemberRole role,
            int choresDone,
            int choresTotal,
            int choresRemaining,
            int stars,
            boolean rewardGoalReached,
            boolean gamesUnlocked
    ) {}
}
