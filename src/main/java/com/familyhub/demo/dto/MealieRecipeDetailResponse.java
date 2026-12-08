package com.familyhub.demo.dto;

import java.util.List;

/** A Mealie recipe with its ingredient lines, for adding them to the grocery list. */
public record MealieRecipeDetailResponse(String slug, String name, String url, String imageUrl,
                                         List<String> ingredients) {
}
