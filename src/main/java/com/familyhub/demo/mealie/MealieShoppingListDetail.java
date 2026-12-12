package com.familyhub.demo.mealie;

import java.time.LocalDateTime;
import java.util.List;

/** A Mealie household shopping list with all of its items. */
public record MealieShoppingListDetail(
        String id,
        String name,
        List<MealieShoppingItem> items,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
