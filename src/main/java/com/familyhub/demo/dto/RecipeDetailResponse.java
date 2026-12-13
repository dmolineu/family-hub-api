package com.familyhub.demo.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record RecipeDetailResponse(
        UUID id,
        String title,
        String imageUrl,
        List<String> ingredients,
        List<String> instructions,
        String note,
        String sourceUrl,
        List<String> tags,
        boolean favorite,
        LocalDateTime updatedAt,
        String mealieSlug,
        List<String> onHandIngredients,
        Double servings
) {
    public RecipeDetailResponse(
            UUID id,
            String title,
            String imageUrl,
            List<String> ingredients,
            List<String> instructions,
            String note,
            String sourceUrl,
            List<String> tags,
            boolean favorite,
            LocalDateTime updatedAt
    ) {
        this(id, title, imageUrl, ingredients, instructions, note, sourceUrl, tags, favorite, updatedAt, null, List.of(), null);
    }

    public RecipeDetailResponse(
            UUID id,
            String title,
            String imageUrl,
            List<String> ingredients,
            List<String> instructions,
            String note,
            String sourceUrl,
            List<String> tags,
            boolean favorite,
            LocalDateTime updatedAt,
            String mealieSlug
    ) {
        this(id, title, imageUrl, ingredients, instructions, note, sourceUrl, tags, favorite, updatedAt, mealieSlug, List.of(), null);
    }

    public RecipeDetailResponse(
            UUID id,
            String title,
            String imageUrl,
            List<String> ingredients,
            List<String> instructions,
            String note,
            String sourceUrl,
            List<String> tags,
            boolean favorite,
            LocalDateTime updatedAt,
            String mealieSlug,
            List<String> onHandIngredients
    ) {
        this(id, title, imageUrl, ingredients, instructions, note, sourceUrl, tags, favorite, updatedAt, mealieSlug, onHandIngredients, null);
    }
}
