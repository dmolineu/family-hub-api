package com.familyhub.demo.dto;

/** Whether Mealie is set up, and where a browser opens it. Never carries the API token. */
public record MealieConfigResponse(boolean enabled, String webUrl, String recipeUrlPrefix) {
}
