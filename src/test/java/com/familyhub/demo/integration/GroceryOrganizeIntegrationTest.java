package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Grocery items sort themselves into aisles: on add (into aisles the family already
 * has), with Organize (which may add an aisle), and by remembering where someone moved
 * an item by hand.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class GroceryOrganizeIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void addingSortsIntoExistingAislesAndOrganizeAddsMissingOnes() throws Exception {
        String token = register();
        String listId = createList(token, "Groceries", "GROCERY");

        // The starter aisles are Produce, Dairy, Pantry, Frozen and Household.
        String broccoli = addItem(token, listId, "2 cups broccoli florets");
        String chicken = addItem(token, listId, "1 lb boneless, skinless chicken breast");
        assertThat(categoryName(token, listId, broccoli)).isEqualTo("Produce");
        assertThat(categoryName(token, listId, chicken)).isNull();

        mockMvc.perform(post("/api/lists/{id}/organize", listId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories[?(@.name == 'Meat & Seafood')]").exists());
        assertThat(categoryName(token, listId, chicken)).isEqualTo("Meat & Seafood");
        assertThat(categoryName(token, listId, broccoli)).isEqualTo("Produce");
    }

    @Test
    void anItemMovedByHandGoesThereNextTime() throws Exception {
        String token = register();
        String listId = createList(token, "Groceries", "GROCERY");
        String gummies = addItem(token, listId, "Gummy bears");
        assertThat(categoryName(token, listId, gummies)).isNull();

        String pantryId = categoryId(token, listId, "Pantry");
        mockMvc.perform(patch("/api/lists/{listId}/items/{itemId}", listId, gummies)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"Gummy bears\", \"completed\": false, \"categoryId\": \"" + pantryId + "\"}"))
                .andExpect(status().isOk());

        String again = addItem(token, listId, "2 gummy bears");
        assertThat(categoryName(token, listId, again)).isEqualTo("Pantry");
    }

    @Test
    void onlyGroceryListsAreOrganized() throws Exception {
        String token = register();
        String todo = createList(token, "Chores", "TODO");
        String milk = addItem(token, todo, "Milk");
        assertThat(categoryName(token, todo, milk)).isNull();
        mockMvc.perform(post("/api/lists/{id}/organize", todo).header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    // ----------------------------------------------------------------- helpers

    private String register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Aisle Family",
                                 "members": [{"name": "Mom", "color": "coral"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ga_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    private String createList(String token, String name, String kind) throws Exception {
        String body = mockMvc.perform(post("/api/lists").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + name + "\", \"kind\": \"" + kind + "\"}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private String addItem(String token, String listId, String text) throws Exception {
        String body = mockMvc.perform(post("/api/lists/{id}/items", listId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"" + text + "\"}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private String detail(String token, String listId) throws Exception {
        return mockMvc.perform(get("/api/lists/{id}", listId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String categoryId(String token, String listId, String name) throws Exception {
        List<String> ids = JsonPath.read(detail(token, listId), "$.data.categories[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }

    /** The name of the item's category, or null when it has none. */
    private String categoryName(String token, String listId, String itemId) throws Exception {
        String body = detail(token, listId);
        List<String> categoryIds = JsonPath.read(body, "$.data.items[?(@.id == '" + itemId + "')].categoryId");
        String categoryId = categoryIds.getFirst();
        if (categoryId == null) {
            return null;
        }
        List<String> names = JsonPath.read(body, "$.data.categories[?(@.id == '" + categoryId + "')].name");
        return names.getFirst();
    }
}
