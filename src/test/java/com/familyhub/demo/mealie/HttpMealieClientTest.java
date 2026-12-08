package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

/** Reading Mealie's recipe API (v3 shapes, from its own openapi.json). */
class HttpMealieClientTest {
    private MockRestServiceServer server;
    private HttpMealieClient client;

    @BeforeEach
    void setUp() {
        MealieProperties properties = new MealieProperties();
        properties.setBaseUrl("http://mealie.test:9925");
        properties.setApiToken("token-123");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpMealieClient(builder.build(), properties);
    }

    @Test
    void searchSendsTheTokenAndTheQueryAndReadsTheItems() {
        server.expect(requestTo(startsWith("http://mealie.test:9925/api/recipes?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer token-123"))
                .andExpect(queryParam("search", "taco%20night"))
                .andExpect(queryParam("perPage", "20"))
                .andRespond(withSuccess("""
                        {"page":1,"per_page":20,"total":2,"total_pages":1,"items":[
                          {"id":"r1","slug":"fish-tacos","name":"Fish Tacos","image":"abc"},
                          {"id":"r2","slug":"taco-soup","name":"Taco Soup","image":null}
                        ]}""", MediaType.APPLICATION_JSON));

        List<MealieRecipeSummary> results = client.search("taco night", 20);

        assertThat(results).containsExactly(
                new MealieRecipeSummary("r1", "fish-tacos", "Fish Tacos", true),
                new MealieRecipeSummary("r2", "taco-soup", "Taco Soup", false));
    }

    @Test
    void recipeReadsIngredientLinesSkippingBlanks() {
        server.expect(requestTo("http://mealie.test:9925/api/recipes/fish-tacos"))
                .andExpect(header("Authorization", "Bearer token-123"))
                .andRespond(withSuccess("""
                        {"id":"r1","slug":"fish-tacos","name":"Fish Tacos","image":"abc",
                         "recipeIngredient":[
                           {"display":"1 lb cod","originalText":"1 pound cod","note":""},
                           {"display":"","originalText":"8 corn tortillas","note":""},
                           {"display":"","originalText":null,"note":"lime wedges"},
                           {"display":"  ","originalText":"","note":""}
                         ]}""", MediaType.APPLICATION_JSON));

        Optional<MealieRecipe> recipe = client.recipe("fish-tacos");

        assertThat(recipe).contains(new MealieRecipe("r1", "fish-tacos", "Fish Tacos", true,
                List.of("1 lb cod", "8 corn tortillas", "lime wedges")));
    }

    @Test
    void recipeIsEmptyWhenMealieHasNoSuchSlug() {
        server.expect(requestTo("http://mealie.test:9925/api/recipes/gone"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.recipe("gone")).isEmpty();
    }
}
