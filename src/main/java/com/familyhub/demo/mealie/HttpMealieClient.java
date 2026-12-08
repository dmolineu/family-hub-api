package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Mealie v3's REST API, read with the server's token. */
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
                    hasText(item.path("image"))));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<MealieRecipe> recipe(String slug) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri(base() + "/api/recipes/{slug}", slug)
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
        for (JsonNode line : body.path("recipeIngredient")) {
            // display is Mealie's parsed line; older or unparsed recipes only have the
            // text as typed, and a few only a note.
            String text = firstText(line, "display", "originalText", "note");
            if (text != null) {
                ingredients.add(text);
            }
        }
        return Optional.of(new MealieRecipe(
                body.path("id").asString(),
                body.path("slug").asString(),
                body.path("name").asString(),
                hasText(body.path("image")),
                ingredients));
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
