package com.familyhub.demo.mealie;

import java.util.List;

/** One Mealie recipe with its ingredients as display lines ("1 lb cod"). */
public record MealieRecipe(String id, String slug, String name, boolean hasImage, List<String> ingredients) {
}
