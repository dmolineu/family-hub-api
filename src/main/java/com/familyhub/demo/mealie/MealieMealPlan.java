package com.familyhub.demo.mealie;

import java.time.LocalDate;

/** One meal plan entry from Mealie's household meal planner. */
public record MealieMealPlan(
        long id,
        LocalDate date,
        String entryType,
        String title,
        String text,
        String recipeId,
        String recipeSlug,
        String recipeName,
        boolean recipeHasImage,
        double recipeScale
) {
    public MealieMealPlan(long id, LocalDate date, String entryType, String title, String text,
                          String recipeId, String recipeSlug, String recipeName, boolean recipeHasImage) {
        this(id, date, entryType, title, text, recipeId, recipeSlug, recipeName, recipeHasImage, 1.0);
    }
}
