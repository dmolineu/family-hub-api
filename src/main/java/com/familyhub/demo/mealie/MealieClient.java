package com.familyhub.demo.mealie;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Reads and writes recipes, meal plans, and shopping lists in Mealie. */
public interface MealieClient {
    /** Recipes matching {@code query} (all recipes when blank), at most {@code limit}. */
    List<MealieRecipeSummary> search(String query, int limit);

    /** The recipe with this slug or UUID, or empty when Mealie has none. */
    Optional<MealieRecipe> recipe(String slugOrId);

    /** Scrapes a recipe URL in Mealie and returns its slug. */
    default String importRecipeByUrl(String url) {
        throw new UnsupportedOperationException("importRecipeByUrl not implemented");
    }

    /** Creates a recipe in Mealie with full metadata and returns its slug. */
    default String createRecipe(String name, String description, List<String> ingredients,
                                List<String> instructions, String orgUrl) {
        throw new UnsupportedOperationException("createRecipe not implemented");
    }

    /** Deletes a recipe in Mealie by slug or UUID. */
    default void deleteRecipe(String slugOrId) {
        throw new UnsupportedOperationException("deleteRecipe not implemented");
    }

    /** Meal plans between {@code startDate} and {@code endDate} inclusive. */
    default List<MealieMealPlan> mealPlans(LocalDate startDate, LocalDate endDate) {
        return List.of();
    }

    /** Creates one meal plan entry in Mealie at default scale (1.0). */
    default MealieMealPlan createMealPlan(LocalDate date, String entryType, String recipeId,
                                          String title, String text) {
        throw new UnsupportedOperationException("createMealPlan not implemented");
    }

    /** Creates one meal plan entry in Mealie with an explicit recipe scale factor. */
    default MealieMealPlan createMealPlan(LocalDate date, String entryType, String recipeId,
                                          String title, String text, double recipeScale) {
        return createMealPlan(date, entryType, recipeId, title, text);
    }

    /** Deletes one meal plan entry in Mealie by its numeric id. */
    default void deleteMealPlan(long id) {
        throw new UnsupportedOperationException("deleteMealPlan not implemented");
    }

    /** All household shopping lists in Mealie. */
    default List<MealieShoppingListSummary> shoppingLists() {
        return List.of();
    }

    /** One shopping list with all of its items, or empty when not found. */
    default Optional<MealieShoppingListDetail> shoppingList(String id) {
        return Optional.empty();
    }

    /** Creates a new household shopping list in Mealie. */
    default MealieShoppingListSummary createShoppingList(String name) {
        throw new UnsupportedOperationException("createShoppingList not implemented");
    }

    /** Adds an item to a Mealie shopping list. */
    default MealieShoppingItem addShoppingItem(String listId, String note) {
        throw new UnsupportedOperationException("addShoppingItem not implemented");
    }

    /** Updates an existing Mealie shopping list item (text and/or checked state). */
    default MealieShoppingItem updateShoppingItem(String itemId, String listId, String note, boolean checked) {
        throw new UnsupportedOperationException("updateShoppingItem not implemented");
    }

    /** Deletes a Mealie shopping list item. */
    default void deleteShoppingItem(String itemId) {
        throw new UnsupportedOperationException("deleteShoppingItem not implemented");
    }
}
