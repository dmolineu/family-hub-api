package com.familyhub.demo.dto;

import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.Reward;

import java.util.List;
import java.util.UUID;

/** A reward on offer. */
public record RewardResponse(
        UUID id,
        String title,
        String description,
        int points,
        /** One emoji, or null. */
        String icon,
        /** Who may ask for it; empty means everyone. */
        List<UUID> memberIds
) {
    /** Maps a catalogue entry; member ids come back in a stable order. */
    public static RewardResponse toDto(Reward reward) {
        return new RewardResponse(reward.getId(), reward.getTitle(), reward.getDescription(), reward.getPoints(),
                reward.getIcon(),
                reward.getMembers().stream().map(FamilyMember::getId).sorted().toList());
    }
}
