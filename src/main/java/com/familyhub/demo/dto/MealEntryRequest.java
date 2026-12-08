package com.familyhub.demo.dto;

import com.familyhub.demo.model.MealEntrySourceType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record MealEntryRequest(
        @NotNull MealEntrySourceType sourceType,
        UUID recipeId,
        String title,
        String imageUrl,
        String note,
        /** A Mealie recipe this meal points at, by its slug; null for none. */
        String mealieSlug
) {
    /** A meal with no Mealie link (the shape before the link existed). */
    public MealEntryRequest(MealEntrySourceType sourceType, UUID recipeId, String title, String imageUrl, String note) {
        this(sourceType, recipeId, title, imageUrl, note, null);
    }
}
