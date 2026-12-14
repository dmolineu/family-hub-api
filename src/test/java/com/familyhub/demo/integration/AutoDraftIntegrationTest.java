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

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Auto-Draft Week's endpoints (plan PLAN-2026-12-13-phase5.md, step 5) when the server
 * has no model or Mealie set up: the wall is told it is unavailable, and why.
 */
@SpringBootTest(properties = {"autodraft.gateway-url=", "mealie.base-url="})
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class AutoDraftIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void saysItIsUnavailableAndWhy() throws Exception {
        String jwt = register();
        mockMvc.perform(get("/api/meals/auto-draft/status").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.reason", containsString("Auto-Draft unavailable")));
        mockMvc.perform(post("/api/meals/auto-draft/preview").header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weekStartDate\": \"2026-12-13\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void applyChecksItsDays() throws Exception {
        mockMvc.perform(post("/api/meals/auto-draft/apply").header("Authorization", "Bearer " + register())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weekStartDate": "2026-12-13",
                                 "days": [{"dayIndex": 9, "recipeId": "%s"}]}""".formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void needsASignIn() throws Exception {
        mockMvc.perform(get("/api/meals/auto-draft/status")).andExpect(status().isUnauthorized());
    }

    private String register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "TestPassword123!", "familyName": "Draft Family",
                                 "members": [{"name": "Mom", "color": "coral"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ad_" + UUID.randomUUID().toString().substring(0, 8))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }
}
