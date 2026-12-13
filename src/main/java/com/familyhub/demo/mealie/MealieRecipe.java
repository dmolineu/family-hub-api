package com.familyhub.demo.mealie;

import java.time.LocalDateTime;
import java.util.List;

/** One Mealie recipe with its ingredients, instructions, metadata, tags, servings, and on-hand flags. */
public record MealieRecipe(
        String id,
        String slug,
        String name,
        boolean hasImage,
        List<String> ingredients,
        List<String> instructions,
        String description,
        String orgUrl,
        List<String> tags,
        LocalDateTime updatedAt,
        double servings,
        List<String> onHandIngredients
) {
    public MealieRecipe(String id, String slug, String name, boolean hasImage, List<String> ingredients) {
        this(id, slug, name, hasImage, ingredients, List.of(), null, null, List.of(), null, 0.0, List.of());
    }

    public MealieRecipe(String id, String slug, String name, boolean hasImage, List<String> ingredients,
                        List<String> instructions, String description, String orgUrl, List<String> tags,
                        LocalDateTime updatedAt) {
        this(id, slug, name, hasImage, ingredients, instructions, description, orgUrl, tags, updatedAt, 0.0, List.of());
    }
}
