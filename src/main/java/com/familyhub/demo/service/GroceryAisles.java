package com.familyhub.demo.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which aisle a typed grocery item belongs in, from a built-in word list. No network
 * and no AI: a family's list is short and the common items are few, and anything the
 * list misses is learned from where someone moves it by hand (see ListService).
 *
 * <p>Words match whole words, singular or plural ("carrot" matches "baby carrots"),
 * and the longest match wins, so "chicken broth" goes to Pantry, not Meat & Seafood.
 */
public final class GroceryAisles {

    private static final Map<String, List<String>> WORDS_BY_AISLE = Map.of(
            "Produce", List.of("apple", "banana", "orange", "lemon", "lime", "grape", "berry", "strawberry",
                    "blueberry", "raspberry", "avocado", "tomato", "potato", "sweet potato", "onion", "green onion",
                    "scallion", "garlic", "ginger", "carrot", "celery", "lettuce", "spinach", "kale", "arugula",
                    "broccoli", "cauliflower", "cucumber", "bell pepper", "red pepper", "yellow pepper",
                    "green pepper", "zucchini", "squash", "mushroom", "corn", "peach", "pear", "plum", "cherry",
                    "melon", "watermelon", "cantaloupe", "pineapple", "mango", "kiwi", "cilantro", "parsley",
                    "basil", "mint", "green bean", "pea", "asparagus", "cabbage", "radish", "beet", "fruit",
                    "salad", "florets"),
            "Dairy", List.of("milk", "butter", "cheese", "cheddar", "mozzarella", "parmesan", "cream cheese",
                    "cottage cheese", "yogurt", "cream", "sour cream", "half and half", "creamer",
                    "coffee creamer", "egg"),
            "Meat & Seafood", List.of("chicken", "beef", "ground beef", "pork", "bacon", "sausage", "ham",
                    "turkey", "steak", "lamb", "salmon", "shrimp", "fish", "cod", "tilapia", "hot dog", "meatball",
                    "deli meat"),
            "Bakery", List.of("bread", "sourdough", "bagel", "bun", "tortilla", "muffin", "english muffin",
                    "croissant", "pita", "baguette"),
            "Pantry", List.of("rice", "pasta", "spaghetti", "noodle", "flour", "sugar", "salt", "pepper", "oil",
                    "olive oil", "sesame oil", "vinegar", "soy sauce", "broth", "stock", "chicken broth",
                    "beef broth", "corn starch", "cornstarch", "baking soda", "baking powder", "honey",
                    "peanut butter", "jelly", "jam", "cereal", "oatmeal", "oats", "black bean", "canned",
                    "tomato sauce", "pasta sauce", "ketchup", "mustard", "mayo", "mayonnaise", "spice", "cinnamon",
                    "vanilla", "syrup", "maple syrup", "tuna", "soup", "red pepper flakes", "salsa"),
            "Frozen", List.of("frozen", "ice cream", "popsicle", "ice"),
            "Snacks", List.of("chips", "tortilla chips", "cracker", "cookie", "pretzel", "popcorn", "granola bar",
                    "chocolate", "nuts", "almond", "trail mix"),
            "Drinks", List.of("water", "sparkling water", "juice", "soda", "coffee", "tea", "beer", "wine",
                    "kombucha", "lemonade", "seltzer"),
            "Household", List.of("paper towel", "toilet paper", "tissue", "napkin", "trash bag", "dish soap",
                    "detergent", "laundry detergent", "soap", "shampoo", "toothpaste", "sponge", "foil",
                    "aluminum foil", "plastic wrap", "zip bag", "battery", "light bulb", "cleaner", "bleach",
                    "diaper", "wipes")
    );

    private static final Map<String, String> AISLE_BY_WORD = new HashMap<>();

    static {
        WORDS_BY_AISLE.forEach((aisle, words) -> words.forEach(word -> AISLE_BY_WORD.put(word, aisle)));
    }

    /** Amounts and units dropped from the front of an item: "2 cups", "1/2 lb", "3". */
    private static final Set<String> UNITS = Set.of("cup", "cups", "tbsp", "tsp", "tablespoon", "tablespoons",
            "teaspoon", "teaspoons", "lb", "lbs", "pound", "pounds", "oz", "ounce", "ounces", "g", "kg", "ml", "l",
            "can", "cans", "pack", "packs", "bag", "bags", "box", "boxes", "dozen", "bunch", "bunches", "jar", "jars",
            "bottle", "bottles", "of");
    private static final Pattern AMOUNT = Pattern.compile("^[0-9][0-9./%-]*$");
    private static final Pattern NOT_A_WORD = Pattern.compile("[^a-z0-9%/.& -]+");

    private GroceryAisles() {}

    /**
     * The aisle an item belongs in by the word list, or empty when no word matches.
     *
     * @param item what someone typed, amounts and all ("1 lb chicken breast")
     */
    public static Optional<String> aisleFor(String item) {
        if (item == null || item.isBlank()) {
            return Optional.empty();
        }
        String text = " " + String.join(" ", words(item)) + " ";
        String best = null;
        for (String word : AISLE_BY_WORD.keySet()) {
            if (matches(text, word) && (best == null || word.length() > best.length())) {
                best = word;
            }
        }
        return Optional.ofNullable(best).map(AISLE_BY_WORD::get);
    }

    /**
     * The item with leading amounts and units dropped, lowercased and single-spaced: the
     * key a family's hand-made aisle choices are remembered by, so "2 gummy bears" and
     * "Gummy bears" are the same item.
     */
    public static String itemKey(String item) {
        List<String> words = words(item);
        int start = 0;
        while (start < words.size() - 1
                && (AMOUNT.matcher(words.get(start)).matches() || UNITS.contains(words.get(start)))) {
            start++;
        }
        String key = String.join(" ", words.subList(start, words.size()));
        return key.length() > 100 ? key.substring(0, 100) : key;
    }

    private static List<String> words(String item) {
        String cleaned = NOT_A_WORD.matcher(item.toLowerCase(Locale.ROOT).replace(',', ' ')).replaceAll(" ").trim();
        return cleaned.isEmpty() ? List.of() : List.of(cleaned.split("\\s+"));
    }

    /** A whole-word match of a (possibly several-word) entry, its last word singular or plural. */
    private static boolean matches(String paddedText, String word) {
        if (paddedText.contains(" " + word + " ") || paddedText.contains(" " + word + "s ")
                || paddedText.contains(" " + word + "es ")) {
            return true;
        }
        return word.endsWith("y") && paddedText.contains(" " + word.substring(0, word.length() - 1) + "ies ");
    }
}
