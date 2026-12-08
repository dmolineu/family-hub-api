package com.familyhub.demo.mealie;

import java.util.List;
import java.util.Optional;

/** Reads recipes from Mealie. Hides the HTTP details from {@link MealieService}. */
public interface MealieClient {
    /** Recipes matching {@code query} (all recipes when blank), at most {@code limit}. */
    List<MealieRecipeSummary> search(String query, int limit);

    /** The recipe with this slug, or empty when Mealie has none. */
    Optional<MealieRecipe> recipe(String slug);
}
