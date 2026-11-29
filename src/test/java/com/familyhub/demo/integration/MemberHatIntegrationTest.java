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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member can wear a hat over their picture (a party hat on a birthday, a Santa hat in
 * December): one of a fixed set the app draws, or none.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class MemberHatIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    private record Family(String token, String mayaId) {}

    @Test
    void aMemberPutsOnAHatAndTakesItOff() throws Exception {
        Family f = register();
        mockMvc.perform(get("/api/family").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.members[0].hat").value(nullValue()));

        setHat(f, f.mayaId(), "\"santa\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hat").value("santa"));
        mockMvc.perform(get("/api/family").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.members[?(@.name == 'Maya')].hat").value("santa"));

        setHat(f, f.mayaId(), "null")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hat").value(nullValue()));
    }

    @Test
    void onlyTheAppsHatsAndOnlyOwnMembers() throws Exception {
        Family f = register();
        Family theirs = register();
        setHat(f, f.mayaId(), "\"sombrero-of-doom\"").andExpect(status().isBadRequest());
        setHat(theirs, f.mayaId(), "\"party\"").andExpect(status().isForbidden());
    }

    @Test
    void aBackupCarriesEachMembersHat() throws Exception {
        Family f = register();
        setHat(f, f.mayaId(), "\"crown\"").andExpect(status().isOk());
        String backup = mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.members[?(@.name == 'Maya')].hat").value("crown"))
                .andReturn().getResponse().getContentAsString();

        Family other = register();
        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(backup))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/family").header("Authorization", auth(other)))
                .andExpect(jsonPath("$.data.members[?(@.name == 'Maya')].hat").value("crown"));
    }

    private Family register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Hat Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ht_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data.family.members[*].id");
        return new Family(JsonPath.read(body, "$.data.token"), ids.get(1));
    }

    private ResultActions setHat(Family f, String memberId, String json) throws Exception {
        return mockMvc.perform(put("/api/family/members/{id}/hat", memberId)
                .header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"hat\": " + json + "}"));
    }

    private String auth(Family f) {
        return "Bearer " + f.token();
    }
}
