package com.familyhub.demo.mealie;

/** One search hit from Mealie. {@code hasImage} is false when the recipe has no photo. */
public record MealieRecipeSummary(String id, String slug, String name, boolean hasImage) {
}
