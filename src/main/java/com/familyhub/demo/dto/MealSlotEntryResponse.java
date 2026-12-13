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
        String mealieSlug,
        /** Serving scale factor from Mealie's meal planner (e.g. 1.5 for 6 servings on a 4-serving recipe). */
        Double recipeScale,
        /** Original serving count of the linked recipe (e.g. 4), for displaying "Scaled 1.5x (6 of 4 servings)". */
        Double recipeServings
) {
    /** An entry with no Mealie link. */
    public MealSlotEntryResponse(UUID id, MealSlotRole role, MealEntrySourceType sourceType, UUID recipeId,
                                 String title, String imageUrl, String note) {
        this(id, role, sourceType, recipeId, title, imageUrl, note, null, null, null);
    }

    /** An entry with a Mealie link and default scale. */
    public MealSlotEntryResponse(UUID id, MealSlotRole role, MealEntrySourceType sourceType, UUID recipeId,
                                 String title, String imageUrl, String note, String mealieSlug) {
        this(id, role, sourceType, recipeId, title, imageUrl, note, mealieSlug, null, null);
    }

    /** An entry with a Mealie link and scale, without original servings. */
    public MealSlotEntryResponse(UUID id, MealSlotRole role, MealEntrySourceType sourceType, UUID recipeId,
                                 String title, String imageUrl, String note, String mealieSlug, Double recipeScale) {
        this(id, role, sourceType, recipeId, title, imageUrl, note, mealieSlug, recipeScale, null);
    }
}
