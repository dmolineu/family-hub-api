package com.familyhub.demo.mealie;

import java.time.LocalDateTime;
import java.util.List;

/** One Mealie recipe with its ingredients, instructions, metadata, and tags. */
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
        LocalDateTime updatedAt
) {
    public MealieRecipe(String id, String slug, String name, boolean hasImage, List<String> ingredients) {
        this(id, slug, name, hasImage, ingredients, List.of(), null, null, List.of(), null);
    }
}
