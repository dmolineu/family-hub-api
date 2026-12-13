package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import com.familyhub.demo.dto.MealieConfigResponse;
import com.familyhub.demo.dto.MealieRecipeDetailResponse;
import com.familyhub.demo.dto.MealieRecipeResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class MealieServiceTest {
    private MealieProperties properties;
    private MealieClient client;
    private MealieService service;

    @BeforeEach
    void setUp() {
        properties = new MealieProperties();
        properties.setBaseUrl("http://mealie.test:9925");
        properties.setWebUrl("https://recipes.example.test/");
        properties.setApiToken("token-123");
        client = mock(MealieClient.class);
        service = new MealieService(properties, client);
    }

    @Test
    void configGivesTheBrowserAddressWithoutTheToken() {
        MealieConfigResponse config = service.config();

        assertThat(config.enabled()).isTrue();
        assertThat(config.webUrl()).isEqualTo("https://recipes.example.test");
        assertThat(config.recipeUrlPrefix()).isEqualTo("https://recipes.example.test/g/home/r/");
    }

    @Test
    void isOffUntilAllThreeSettingsAreGiven() {
        properties.setApiToken(" ");

        assertThat(service.config().enabled()).isFalse();
        assertThatThrownBy(() -> service.search("soup"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Mealie is not set up");
        verifyNoInteractions(client);
    }

    @Test
    void searchBuildsTheRecipeAndImageAddresses() {
        given(client.search("soup", MealieService.SEARCH_LIMIT)).willReturn(List.of(
                new MealieRecipeSummary("r1", "taco-soup", "Taco Soup", true),
                new MealieRecipeSummary("r2", "pea-soup", "Pea Soup", false)));

        List<MealieRecipeResponse> results = service.search("  soup ");

        assertThat(results).containsExactly(
                new MealieRecipeResponse("taco-soup", "Taco Soup",
                        "https://recipes.example.test/g/home/r/taco-soup",
                        "https://recipes.example.test/api/media/recipes/r1/images/min-original.webp"),
                new MealieRecipeResponse("pea-soup", "Pea Soup",
                        "https://recipes.example.test/g/home/r/pea-soup", null));
    }

    @Test
    void anEmptySearchListsRecentRecipes() {
        given(client.search("", MealieService.SEARCH_LIMIT)).willReturn(List.of());

        assertThat(service.search(null)).isEmpty();
    }

    @Test
    void recipeGivesItsIngredients() {
        given(client.recipe("taco-soup")).willReturn(Optional.of(
                new MealieRecipe("r1", "taco-soup", "Taco Soup", false, List.of("1 can beans", "1 onion"))));

        MealieRecipeDetailResponse detail = service.recipe("taco-soup");

        assertThat(detail.name()).isEqualTo("Taco Soup");
        assertThat(detail.url()).isEqualTo("https://recipes.example.test/g/home/r/taco-soup");
        assertThat(detail.ingredients()).containsExactly("1 can beans", "1 onion");
    }

    @Test
    void anUnknownRecipeIsNotFound() {
        given(client.recipe("gone")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.recipe("gone")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aSlugThatIsNotMealiesShapeIsRefusedBeforeAnyCall() {
        assertThatThrownBy(() -> service.recipe("../admin"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Mealie recipe");
        verifyNoInteractions(client);
    }

    @Test
    void mealieDownIsAServiceUnavailableWithAPlainMessage() {
        given(client.search(anyString(), anyInt())).willThrow(new ResourceAccessException("refused"));

        assertThatThrownBy(() -> service.search("soup"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Mealie did not answer");
    }

    @Test
    void normalizeSlugAcceptsMealieSlugsAndBlank() {
        assertThat(MealieService.normalizeSlug("fish-tacos-2")).isEqualTo("fish-tacos-2");
        assertThat(MealieService.normalizeSlug("  ")).isNull();
        assertThat(MealieService.normalizeSlug(null)).isNull();
        assertThatThrownBy(() -> MealieService.normalizeSlug("Fish Tacos")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MealieService.normalizeSlug("a".repeat(201))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void listRecipesMapsMealieLibraryIntoFamilyHubSummaries() {
        java.util.UUID id = java.util.UUID.randomUUID();
        given(client.search("", MealieService.LIBRARY_LIMIT)).willReturn(List.of(
                new MealieRecipeSummary(id.toString(), "greek-chicken", "Greek Chicken", true,
                        List.of("Healthy", "Grill"), java.time.LocalDateTime.of(2026, 12, 12, 12, 0))));

        var list = service.listRecipes();

        assertThat(list).hasSize(1);
        assertThat(list.get(0).id()).isEqualTo(id);
        assertThat(list.get(0).title()).isEqualTo("Greek Chicken");
        assertThat(list.get(0).mealieSlug()).isEqualTo("greek-chicken");
        assertThat(list.get(0).tags()).containsExactly("Healthy", "Grill");
        assertThat(list.get(0).imageUrl()).contains(id.toString());
    }

    @Test
    void getMealBoardMapsMealieMealPlansAndSidesToWeeklySlots() {
        java.time.LocalDate sunday = java.time.LocalDate.of(2026, 12, 13);
        java.util.UUID recipeId = java.util.UUID.randomUUID();
        given(client.mealPlans(sunday, sunday.plusDays(6))).willReturn(List.of(
                new MealieMealPlan(10L, sunday, "dinner", "", "Grill outside",
                        recipeId.toString(), "greek-chicken", "Greek Chicken", true),
                new MealieMealPlan(11L, sunday, "side", "Roasted Broccoli", "",
                        null, null, null, false)));

        var board = service.getMealBoard(sunday);

        assertThat(board.days()).hasSize(7);
        var sundayDinner = board.days().get(0).slots().stream()
                .filter(s -> s.mealType() == com.familyhub.demo.model.MealType.DINNER)
                .findFirst().orElseThrow();
        assertThat(sundayDinner.primary().title()).isEqualTo("Greek Chicken");
        assertThat(sundayDinner.primary().mealieSlug()).isEqualTo("greek-chicken");
        assertThat(sundayDinner.extras()).hasSize(1);
        assertThat(sundayDinner.extras().get(0).title()).isEqualTo("Roasted Broccoli");
    }

    @Test
    void groceryListsReadAndClearMealieShoppingList() {
        java.util.UUID listId = java.util.UUID.randomUUID();
        java.util.UUID item1 = java.util.UUID.randomUUID();
        java.util.UUID item2 = java.util.UUID.randomUUID();
        given(client.shoppingLists()).willReturn(List.of(new MealieShoppingListSummary(listId.toString(), "Groceries")));
        given(client.shoppingList(listId.toString())).willReturn(Optional.of(new MealieShoppingListDetail(
                listId.toString(), "Groceries", List.of(
                        new MealieShoppingItem(item1.toString(), listId.toString(), "Apples", false, null, null, null, null),
                        new MealieShoppingItem(item2.toString(), listId.toString(), "Milk", true, null, null, null, null)),
                null, null)));

        var lists = service.getGroceryLists();
        assertThat(lists).hasSize(1);
        assertThat(lists.get(0).totalItems()).isEqualTo(2);
        assertThat(lists.get(0).completedItems()).isEqualTo(1);

        var cleared = service.clearCompletedGroceryItems(listId);
        assertThat(cleared.removedCount()).isEqualTo(1);
    }

    @Test
    void scaleForTargetServingsScalesToSixServingsCleanly() {
        assertThat(MealieService.scaleForTargetServings(4.0, 6.0)).isEqualTo(1.5);
        assertThat(MealieService.scaleForTargetServings(6.0, 6.0)).isEqualTo(1.0);
        assertThat(MealieService.scaleForTargetServings(8.0, 6.0)).isEqualTo(0.75);
        assertThat(MealieService.scaleForTargetServings(0.0, 6.0)).isEqualTo(1.0);
    }

    @Test
    void recipeDetailCarriesOnHandIngredientsFromMealie() {
        java.util.UUID id = java.util.UUID.randomUUID();
        given(client.recipe(id.toString())).willReturn(Optional.of(new MealieRecipe(
                id.toString(), "lemon-chicken", "Lemon Chicken", true,
                List.of("1 lb chicken", "1 tsp kosher salt", "2 tbsp olive oil"),
                List.of("Cook it."), null, null, List.of("Healthy"), null, 4.0,
                List.of("1 tsp kosher salt", "2 tbsp olive oil"))));

        var detail = service.getRecipeDetail(id);

        assertThat(detail.onHandIngredients()).containsExactly("1 tsp kosher salt", "2 tbsp olive oil");
    }
}
