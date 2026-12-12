package com.familyhub.demo.mealie;

import java.time.LocalDateTime;
import java.util.List;

/** One search hit from Mealie. {@code hasImage} is false when the recipe has no photo. */
public record MealieRecipeSummary(
        String id,
        String slug,
        String name,
        boolean hasImage,
        List<String> tags,
        LocalDateTime updatedAt
) {
    public MealieRecipeSummary(String id, String slug, String name, boolean hasImage) {
        this(id, slug, name, hasImage, List.of(), null);
    }
}
