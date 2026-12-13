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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class Phase4KitchenAndMemoriesIntegrationTest {
    private static final String PASSWORD = "test-password-123";

    @Autowired
    private MockMvc mockMvc;

    private record FamilyCtx(String token, String momId, String mayaId) {}

    private FamilyCtx register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Kitchen Family",
                                 "members": [{"name": "Mom", "color": "coral"},
                                             {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("p4_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data.family.members[*].id");
        return new FamilyCtx(JsonPath.read(body, "$.data.token"), ids.get(0), ids.get(1));
    }

    @Test
    void countdownsPollsWallDrawingsAndMemoriesWorkEndToEnd() throws Exception {
        FamilyCtx f = register();
        String auth = "Bearer " + f.token();
        LocalDate target = LocalDate.now().plusDays(10);

        // 1. Toggle event countdown on, list it, then toggle off
        mockMvc.perform(put("/api/countdowns")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventKey": "evt-trip-1", "title": "Beach Trip", "targetDate": "%s", "enabled": true}
                                """.formatted(target)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Beach Trip"));

        mockMvc.perform(get("/api/countdowns").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].eventKey").value("evt-trip-1"));

        mockMvc.perform(put("/api/countdowns")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventKey": "evt-trip-1", "title": "Beach Trip", "targetDate": "%s", "enabled": false}
                                """.formatted(target)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/countdowns").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        // 2. Create 1-tap wall poll, cast votes, and close
        String pollBody = mockMvc.perform(post("/api/polls")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question": "Friday dinner?", "options": ["Pizza", "Tacos", "Sushi"]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String pollId = JsonPath.read(pollBody, "$.data.id");

        mockMvc.perform(post("/api/polls/{id}/vote", pollId)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"" + f.mayaId() + "\", \"optionIndex\": 0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.votes", hasSize(1)))
                .andExpect(jsonPath("$.data.votes[0].memberName").value("Maya"));

        mockMvc.perform(post("/api/polls/{id}/close", pollId).header("Authorization", auth))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/polls").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        // 3. Finger-drawn wall note (PNG data URL with empty text)
        mockMvc.perform(post("/api/wall-messages")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text": "", "fromMemberId": "%s",
                                 "drawingDataUrl": "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="}
                                """.formatted(f.mayaId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.drawingDataUrl").isNotEmpty());

        // 4. On-This-Day memories returns 200 OK (empty list for fresh family)
        mockMvc.perform(get("/api/photos/on-this-day").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }
}
