package com.familyhub.demo.dto;

/** A Mealie recipe in a search: its page address and, when it has one, a small photo. */
public record MealieRecipeResponse(String slug, String name, String url, String imageUrl) {
}
