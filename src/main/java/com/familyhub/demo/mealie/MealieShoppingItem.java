package com.familyhub.demo.mealie;

import java.time.LocalDateTime;

/** One item in a Mealie household shopping list. */
public record MealieShoppingItem(
        String id,
        String shoppingListId,
        String text,
        boolean checked,
        String labelId,
        String labelName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
