package com.familyhub.demo.dto;

import com.familyhub.demo.model.MealEntrySourceType;
import com.familyhub.demo.model.MealSlotRole;

import java.util.UUID;

public record MealSlotEntryResponse(
        UUID id,
        MealSlotRole role,
        MealEntrySourceType sourceType,
        UUID recipeId,
        String title,
        String imageUrl,
        String note,
        /** A Mealie recipe this meal points at, by its slug; null for none. */
        String mealieSlug
) {
    /** An entry with no Mealie link. */
    public MealSlotEntryResponse(UUID id, MealSlotRole role, MealEntrySourceType sourceType, UUID recipeId,
                                 String title, String imageUrl, String note) {
        this(id, role, sourceType, recipeId, title, imageUrl, note, null);
    }
}
