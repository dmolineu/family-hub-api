package com.familyhub.demo.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Which aisle a typed grocery item belongs in, from a built-in word list. */
class GroceryAislesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1 lb boneless, skinless chicken breast | Meat & Seafood",
            "2 cups broccoli florets                | Produce",
            "1/2 cup baby carrots                   | Produce",
            "1 tbsp corn starch                     | Pantry",
            // The longest match wins: chicken broth is a can on a shelf, not meat.
            "1/4 cup low sodium chicken broth       | Pantry",
            "Paper towels                           | Household",
            "peanut butter                          | Pantry",
            "Butter                                 | Dairy",
            "2% milk                                | Dairy",
            "frozen peas                            | Frozen",
            "Sourdough bread                        | Bakery",
            "Sparkling water                        | Drinks",
            "Tortilla chips                         | Snacks",
            "Salmon fillets                         | Meat & Seafood",
            "Bananas                                | Produce",
            "eggs                                   | Dairy",
    })
    void knownItemsGoToTheirAisle(String item, String aisle) {
        assertThat(GroceryAisles.aisleFor(item)).contains(aisle);
    }

    @Test
    void unknownItemsHaveNoAisle() {
        assertThat(GroceryAisles.aisleFor("xyzzy")).isEmpty();
        assertThat(GroceryAisles.aisleFor("   ")).isEmpty();
    }

    @Test
    void anItemsKeyDropsAmountsUnitsAndCase() {
        assertThat(GroceryAisles.itemKey("2 cups Broccoli florets")).isEqualTo("broccoli florets");
        assertThat(GroceryAisles.itemKey("1/2 lb  Ground beef ")).isEqualTo("ground beef");
        assertThat(GroceryAisles.itemKey("Paper towels")).isEqualTo("paper towels");
        assertThat(GroceryAisles.itemKey("3 Gummy Bears")).isEqualTo("gummy bears");
    }
}
