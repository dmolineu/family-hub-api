package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Short typed messages for the wall ("Dinner in 10 minutes!"), which the wall shows and
 * reads aloud. A message shows until someone dismisses it or a day has passed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class WallMessageIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private record Family(String token, String momId) {}

    @Test
    void aMessageShowsNewestFirstUntilDismissed() throws Exception {
        Family f = register();
        String first = send(f, "{\"text\": \"  Dinner in 10 minutes!  \", \"fromMemberId\": \"" + f.momId() + "\"}");
        send(f, "{\"text\": \"Shoes on, we leave at 8\"}");

        mockMvc.perform(get("/api/wall-messages").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].text").value("Shoes on, we leave at 8"))
                .andExpect(jsonPath("$.data[0].fromName").doesNotExist())
                .andExpect(jsonPath("$.data[1].text").value("Dinner in 10 minutes!"))
                .andExpect(jsonPath("$.data[1].fromName").value("Mom"))
                .andExpect(jsonPath("$.data[1].createdAt").exists());

        mockMvc.perform(post("/api/wall-messages/{id}/dismiss", first).header("Authorization", auth(f)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wall-messages").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void aMessageOlderThanADayIsGone() throws Exception {
        Family f = register();
        String id = send(f, "{\"text\": \"Old news\"}");
        jdbcTemplate.update("UPDATE wall_message SET created_at = now() - interval '25 hours' WHERE id = ?::uuid", id);

        mockMvc.perform(get("/api/wall-messages").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void emptyOrLongMessagesAndOtherFamiliesAreRefused() throws Exception {
        Family f = register();
        Family other = register();
        mockMvc.perform(post("/api/wall-messages").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"   \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/wall-messages").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"" + "a".repeat(281) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/wall-messages").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"Hi\", \"fromMemberId\": \"" + other.momId() + "\"}"))
                .andExpect(status().isNotFound());

        String mine = send(f, "{\"text\": \"Mine\"}");
        mockMvc.perform(get("/api/wall-messages").header("Authorization", auth(other)))
                .andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(post("/api/wall-messages/{id}/dismiss", mine).header("Authorization", auth(other)))
                .andExpect(status().isNotFound());
    }

    private String send(Family f, String json) throws Exception {
        String body = mockMvc.perform(post("/api/wall-messages").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private Family register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Message Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("wm_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data.family.members[*].id");
        return new Family(JsonPath.read(body, "$.data.token"), ids.get(0));
    }

    private String auth(Family f) {
        return "Bearer " + f.token();
    }
}
