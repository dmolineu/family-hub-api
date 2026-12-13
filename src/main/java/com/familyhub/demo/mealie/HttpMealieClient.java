package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Mealie v3's REST API, read and written with the server's token. */
@Component
public class HttpMealieClient implements MealieClient {
    private final RestClient restClient;
    private final MealieProperties properties;

    /**
     * Builds the client with short timeouts: a slow Mealie must not hold up a meal screen.
     *
     * @param properties where Mealie is and the token to use
     */
    @Autowired
    public HttpMealieClient(MealieProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    HttpMealieClient(RestClient restClient, MealieProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    private static ClientHttpRequestFactory requestFactory(MealieProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                // Mealie runs Uvicorn over plain HTTP; Java's default HTTP/2 h2c upgrade
                // causes Uvicorn to reject POST/PUT/PATCH with 400 "Invalid HTTP request received."
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** {@inheritDoc} */
    @Override
    public List<MealieRecipeSummary> search(String query, int limit) {
        JsonNode body = restClient.get()
                .uri(base() + "/api/recipes?search={q}&perPage={n}&page=1&orderBy=name&orderDirection=asc",
                        query, limit)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve()
                .body(JsonNode.class);
        List<MealieRecipeSummary> results = new ArrayList<>();
        if (body == null) {
            return results;
        }
        for (JsonNode item : body.path("items")) {
            results.add(new MealieRecipeSummary(
                    item.path("id").asString(),
                    item.path("slug").asString(),
                    item.path("name").asString(),
                    hasText(item.path("image")),
                    parseTags(item),
                    parseDateTime(item.path("updatedAt"))));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<MealieRecipe> recipe(String slugOrId) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri(base() + "/api/recipes/{slug}", slugOrId)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
        if (body == null) {
            return Optional.empty();
        }
        List<String> ingredients = new ArrayList<>();
        List<String> onHandIngredients = new ArrayList<>();
        for (JsonNode line : body.path("recipeIngredient")) {
            String text = firstText(line, "display", "originalText", "note");
            if (text != null) {
                ingredients.add(text);
                JsonNode householdsOnHand = line.path("food").path("householdsWithIngredientFood");
                if (householdsOnHand != null && householdsOnHand.isArray() && !householdsOnHand.isEmpty()) {
                    onHandIngredients.add(text);
                }
            }
        }
        List<String> instructions = new ArrayList<>();
        for (JsonNode step : body.path("recipeInstructions")) {
            String text = firstText(step, "text", "summary", "title");
            if (text != null) {
                instructions.add(text);
            }
        }
        double servings = body.path("recipeServings").asDouble(0.0);
        return Optional.of(new MealieRecipe(
                body.path("id").asString(),
                body.path("slug").asString(),
                body.path("name").asString(),
                hasText(body.path("image")),
                ingredients,
                instructions,
                firstText(body, "description"),
                firstText(body, "orgURL"),
                parseTags(body),
                parseDateTime(body.path("updatedAt")),
                servings,
                onHandIngredients));
    }

    /** {@inheritDoc} */
    @Override
    public String importRecipeByUrl(String url) {
        Map<String, Object> payload = Map.of("url", url, "includeTags", false);
        String slug = restClient.post()
                .uri(base() + "/api/recipes/create/url")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);
        return unquote(slug);
    }

    /** {@inheritDoc} */
    @Override
    public String createRecipe(String name, String description, List<String> ingredients,
                               List<String> instructions, String orgUrl) {
        String rawSlug = restClient.post()
                .uri(base() + "/api/recipes")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", name))
                .retrieve()
                .body(String.class);
        String slug = unquote(rawSlug);
        Map<String, Object> patch = new LinkedHashMap<>();
        if (description != null) {
            patch.put("description", description);
        }
        if (orgUrl != null) {
            patch.put("orgURL", orgUrl);
        }
        if (ingredients != null) {
            patch.put("recipeIngredient", ingredients.stream()
                    .map(line -> Map.of("note", line, "display", line))
                    .toList());
        }
        if (instructions != null) {
            patch.put("recipeInstructions", instructions.stream()
                    .map(step -> Map.of("text", step))
                    .toList());
        }
        if (!patch.isEmpty()) {
            restClient.patch()
                    .uri(base() + "/api/recipes/{slug}", slug)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(patch)
                    .retrieve()
                    .toBodilessEntity();
        }
        return slug;
    }

    /** {@inheritDoc} */
    @Override
    public void deleteRecipe(String slugOrId) {
        try {
            restClient.delete()
                    .uri(base() + "/api/recipes/{slug}", slugOrId)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw e;
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<MealieMealPlan> mealPlans(LocalDate startDate, LocalDate endDate) {
        JsonNode body = restClient.get()
                .uri(base() + "/api/households/mealplans?start_date={s}&end_date={e}&perPage=200&page=1",
                        startDate.toString(), endDate.toString())
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve()
                .body(JsonNode.class);
        List<MealieMealPlan> results = new ArrayList<>();
        if (body == null) {
            return results;
        }
        for (JsonNode item : body.path("items")) {
            results.add(parseMealPlan(item));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public MealieMealPlan createMealPlan(LocalDate date, String entryType, String recipeId,
                                         String title, String text) {
        return createMealPlan(date, entryType, recipeId, title, text, 1.0);
    }

    /** {@inheritDoc} */
    @Override
    public MealieMealPlan createMealPlan(LocalDate date, String entryType, String recipeId,
                                         String title, String text, double recipeScale) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("date", date.toString());
        payload.put("entryType", entryType);
        payload.put("title", title == null ? "" : title);
        payload.put("text", text == null ? "" : text);
        payload.put("recipeId", recipeId);
        payload.put("recipeScale", recipeScale > 0 ? recipeScale : 1.0);
        JsonNode body = restClient.post()
                .uri(base() + "/api/households/mealplans")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);
        return parseMealPlan(body);
    }

    /** {@inheritDoc} */
    @Override
    public void deleteMealPlan(long id) {
        try {
            restClient.delete()
                    .uri(base() + "/api/households/mealplans/{id}", id)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw e;
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<MealieShoppingListSummary> shoppingLists() {
        JsonNode body = restClient.get()
                .uri(base() + "/api/households/shopping/lists?perPage=50&page=1")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve()
                .body(JsonNode.class);
        List<MealieShoppingListSummary> results = new ArrayList<>();
        if (body == null) {
            return results;
        }
        for (JsonNode item : body.path("items")) {
            results.add(new MealieShoppingListSummary(
                    item.path("id").asString(),
                    item.path("name").asString()));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<MealieShoppingListDetail> shoppingList(String id) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri(base() + "/api/households/shopping/lists/{id}", id)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
        if (body == null) {
            return Optional.empty();
        }
        List<MealieShoppingItem> items = new ArrayList<>();
        for (JsonNode it : body.path("listItems")) {
            items.add(parseShoppingItem(it, id));
        }
        return Optional.of(new MealieShoppingListDetail(
                body.path("id").asString(),
                body.path("name").asString(),
                items,
                parseDateTime(body.path("createdAt")),
                parseDateTime(body.path("updatedAt"))));
    }

    /** {@inheritDoc} */
    @Override
    public MealieShoppingListSummary createShoppingList(String name) {
        JsonNode body = restClient.post()
                .uri(base() + "/api/households/shopping/lists")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", name))
                .retrieve()
                .body(JsonNode.class);
        return new MealieShoppingListSummary(body.path("id").asString(), body.path("name").asString());
    }

    /** {@inheritDoc} */
    @Override
    public MealieShoppingItem addShoppingItem(String listId, String note) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("shoppingListId", listId);
        payload.put("note", note);
        payload.put("checked", false);
        payload.put("isFood", false);
        payload.put("quantity", 1);
        JsonNode body = restClient.post()
                .uri(base() + "/api/households/shopping/items")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);
        JsonNode created = body != null && body.has("createdItems") && body.path("createdItems").isArray()
                && !body.path("createdItems").isEmpty()
                ? body.path("createdItems").get(0)
                : body;
        return parseShoppingItem(created, listId);
    }

    /** {@inheritDoc} */
    @Override
    public MealieShoppingItem updateShoppingItem(String itemId, String listId, String note, boolean checked) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", itemId);
        payload.put("shoppingListId", listId);
        payload.put("note", note);
        payload.put("checked", checked);
        payload.put("isFood", false);
        payload.put("quantity", 1);
        JsonNode body = restClient.put()
                .uri(base() + "/api/households/shopping/items/{id}", itemId)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);
        JsonNode updated = body != null && body.has("updatedItems") && body.path("updatedItems").isArray()
                && !body.path("updatedItems").isEmpty()
                ? body.path("updatedItems").get(0)
                : body;
        return parseShoppingItem(updated, listId);
    }

    /** {@inheritDoc} */
    @Override
    public void deleteShoppingItem(String itemId) {
        try {
            restClient.delete()
                    .uri(base() + "/api/households/shopping/items/{id}", itemId)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw e;
            }
        }
    }

    private MealieMealPlan parseMealPlan(JsonNode item) {
        JsonNode recipe = item.path("recipe");
        boolean hasRecipe = recipe != null && !recipe.isMissingNode() && !recipe.isNull() && hasText(recipe.path("id"));
        return new MealieMealPlan(
                item.path("id").asLong(),
                LocalDate.parse(item.path("date").asString()),
                item.path("entryType").asString("dinner"),
                firstText(item, "title"),
                firstText(item, "text"),
                hasText(item.path("recipeId")) ? item.path("recipeId").asString() : (hasRecipe ? recipe.path("id").asString() : null),
                hasRecipe ? firstText(recipe, "slug") : null,
                hasRecipe ? firstText(recipe, "name") : null,
                hasRecipe && hasText(recipe.path("image")),
                item.path("recipeScale").asDouble(1.0),
                hasRecipe ? recipe.path("recipeServings").asDouble(0.0) : 0.0);
    }

    private MealieShoppingItem parseShoppingItem(JsonNode item, String fallbackListId) {
        boolean isFood = item.path("isFood").asBoolean(false) || (item.has("food") && !item.path("food").isNull());
        String text = isFood
                ? firstText(item, "display", "note")
                : firstText(item, "note", "display");
        JsonNode label = item.path("label");
        String labelId = hasText(item.path("labelId")) ? item.path("labelId").asString()
                : (label != null && hasText(label.path("id")) ? label.path("id").asString() : null);
        String labelName = label != null && hasText(label.path("name")) ? label.path("name").asString() : null;
        return new MealieShoppingItem(
                item.path("id").asString(),
                hasText(item.path("shoppingListId")) ? item.path("shoppingListId").asString() : fallbackListId,
                text == null ? "" : text,
                item.path("checked").asBoolean(false),
                labelId,
                labelName,
                parseDateTime(item.path("createdAt")),
                parseDateTime(item.path("updatedAt")));
    }

    private static List<String> parseTags(JsonNode node) {
        Set<String> tags = new LinkedHashSet<>();
        for (JsonNode t : node.path("tags")) {
            String name = firstText(t, "name");
            if (name != null) {
                tags.add(name);
            }
        }
        for (JsonNode c : node.path("recipeCategory")) {
            String name = firstText(c, "name");
            if (name != null) {
                tags.add(name);
            }
        }
        return List.copyOf(tags);
    }

    private static LocalDateTime parseDateTime(JsonNode node) {
        if (!hasText(node)) {
            return null;
        }
        String raw = node.asString().trim();
        try {
            return OffsetDateTime.parse(raw).toLocalDateTime();
        } catch (Exception ignored) {
            try {
                return LocalDateTime.parse(raw);
            } catch (Exception ignored2) {
                return null;
            }
        }
    }

    private static String unquote(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String base() {
        String url = properties.getBaseUrl().trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private String bearer() {
        return "Bearer " + properties.getApiToken().trim();
    }

    private static boolean hasText(JsonNode node) {
        return node != null && node.isString() && !node.asString().isBlank();
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.path(field);
            if (hasText(value)) {
                return value.asString().trim();
            }
        }
        return null;
    }
}
