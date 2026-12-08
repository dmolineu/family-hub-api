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
}
