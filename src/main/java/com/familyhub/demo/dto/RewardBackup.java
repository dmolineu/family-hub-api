package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** A reward on offer, in the family backup. Archived rewards and asks are left out. */
public record RewardBackup(
        @NotBlank String title,
        String description,
        int points,
        /** Absent in backups taken before icons existed. */
        String icon,
        /** Member refs in this file; absent or empty means everyone. */
        List<String> members
) {
    /** The shape before icons and chosen members. */
    public RewardBackup(String title, String description, int points) {
        this(title, description, points, null, null);
    }
}
