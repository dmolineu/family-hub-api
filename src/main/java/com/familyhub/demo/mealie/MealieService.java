package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import com.familyhub.demo.dto.MealieConfigResponse;
import com.familyhub.demo.dto.MealieRecipeDetailResponse;
import com.familyhub.demo.dto.MealieRecipeResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The family's Mealie recipe box, as FamilyHub uses it: where a browser opens it, a recipe
 * search for linking a dinner, and one recipe's ingredients for the grocery list. Every
 * family on this server shares the one Mealie (this server runs one household).
 */
@Slf4j
@Service
public class MealieService {
    /** The most recipes a search returns. */
    public static final int SEARCH_LIMIT = 20;

    /** Mealie's slugs: lower-case letters and digits joined by single hyphens. */
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final int SLUG_MAX_LENGTH = 200;

    private final MealieProperties properties;
    private final MealieClient client;

    /**
     * @param properties the server's Mealie settings
     * @param client     reads Mealie's API
     */
    public MealieService(MealieProperties properties, MealieClient client) {
        this.properties = properties;
        this.client = client;
    }

    /**
     * Whether Mealie is set up on this server, and where a browser opens it.
     *
     * @return the browser-side settings; never the token
     */
    public MealieConfigResponse config() {
        if (!enabled()) {
            return new MealieConfigResponse(false, null, null);
        }
        return new MealieConfigResponse(true, webUrl(), recipeUrlPrefix());
    }

    /**
     * Recipes whose name matches, for linking a meal.
     *
     * @param query what was typed; blank lists recipes by name
     * @return at most {@link #SEARCH_LIMIT} recipes
     */
    public List<MealieRecipeResponse> search(String query) {
        requireEnabled();
        String trimmed = query == null ? "" : query.trim();
        return call(() -> client.search(trimmed, SEARCH_LIMIT)).stream()
                .map(r -> new MealieRecipeResponse(r.slug(), r.name(), recipeUrl(r.slug()), imageUrl(r.id(), r.hasImage())))
                .toList();
    }

    /**
     * One recipe with its ingredient lines.
     *
     * @param slug the recipe's Mealie slug
     * @return the recipe
     * @throws ResourceNotFoundException when Mealie has no such recipe
     */
    public MealieRecipeDetailResponse recipe(String slug) {
        String checked = normalizeSlug(slug);
        if (checked == null) {
            throw new BadRequestException("A Mealie recipe is needed.");
        }
        requireEnabled();
        MealieRecipe recipe = call(() -> client.recipe(checked))
                .orElseThrow(() -> new ResourceNotFoundException("Mealie recipe not found: " + checked));
        return new MealieRecipeDetailResponse(recipe.slug(), recipe.name(), recipeUrl(recipe.slug()),
                imageUrl(recipe.id(), recipe.hasImage()), recipe.ingredients());
    }

    /**
     * Checks a Mealie recipe slug from a request.
     *
     * @param value the slug as sent
     * @return the trimmed slug, or null when blank (no link)
     * @throws BadRequestException when it is not in Mealie's slug shape
     */
    public static String normalizeSlug(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > SLUG_MAX_LENGTH || !SLUG.matcher(trimmed).matches()) {
            throw new BadRequestException("A Mealie recipe link must be the recipe's slug, like 'fish-tacos'.");
        }
        return trimmed;
    }

    private boolean enabled() {
        return !isBlank(properties.getBaseUrl()) && !isBlank(properties.getWebUrl())
                && !isBlank(properties.getApiToken());
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw new ServiceUnavailableException(
                    "Mealie is not set up on this server (MEALIE_BASE_URL, MEALIE_WEB_URL, MEALIE_API_TOKEN).");
        }
    }

    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            log.warn("Mealie request failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Mealie did not answer. Try again in a minute.", e);
        }
    }

    private String webUrl() {
        String url = properties.getWebUrl().trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private String recipeUrlPrefix() {
        return webUrl() + "/g/" + properties.getGroupSlug().trim() + "/r/";
    }

    private String recipeUrl(String slug) {
        return recipeUrlPrefix() + slug;
    }

    private String imageUrl(String id, boolean hasImage) {
        return hasImage && !isBlank(id)
                ? webUrl() + "/api/media/recipes/" + id + "/images/min-original.webp"
                : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
