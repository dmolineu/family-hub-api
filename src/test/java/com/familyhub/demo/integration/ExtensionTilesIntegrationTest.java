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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A parent chooses which Home strip tiles the wall shows (Settings, behind the parent PIN).
 * A script can send a tile hidden until a parent picks it (smart plugs), and a parent's
 * choice outlasts the script's next push.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class ExtensionTilesIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    private record Family(String jwt, String automation, String momId) {}

    @Test
    void tilesSentHiddenStayOffTheWallButAreListedForParents() throws Exception {
        Family f = registerFamily();
        pushPool(f);
        pushPlugs(f);

        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.widgets[*].key", containsInAnyOrder("pump", "today")));

        mockMvc.perform(get("/api/extensions/tiles").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(4)))
                .andExpect(jsonPath("$.data[?(@.source == 'plugs' && @.key == 'noise')].visible").value(contains(false)))
                .andExpect(jsonPath("$.data[?(@.source == 'plugs' && @.key == 'noise')].title").value(contains("Noise machine")))
                .andExpect(jsonPath("$.data[?(@.source == 'pool' && @.key == 'pump')].visible").value(contains(true)));
    }

    @Test
    void aParentsChoiceDecidesAndOutlastsTheNextPush() throws Exception {
        Family f = registerFamily();
        pushPool(f);
        pushPlugs(f);

        setVisible(f, "plugs", "noise", true, parentPass(f));
        setVisible(f, "pool", "today", false, parentPass(f));
        // The script's next push keeps sending the plug hidden by default; the choice wins.
        pushPool(f);
        pushPlugs(f);

        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.widgets[*].key", containsInAnyOrder("pump", "noise")));
        mockMvc.perform(get("/api/extensions/tiles").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data[?(@.key == 'today')].visible").value(contains(false)))
                .andExpect(jsonPath("$.data[?(@.key == 'lamp')].visible").value(contains(false)));
    }

    @Test
    void changingATileNeedsTheParentUnlock() throws Exception {
        Family f = registerFamily();
        pushPlugs(f);
        mockMvc.perform(put("/api/extensions/tiles/{source}/{key}", "plugs", "noise")
                        .header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visible\": true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void automationTokensCannotSeeOrChooseTiles() throws Exception {
        Family f = registerFamily();
        mockMvc.perform(get("/api/extensions/tiles").header("Authorization", "Bearer " + f.automation()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/extensions/tiles/{source}/{key}", "plugs", "noise")
                        .header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visible\": true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aChoiceNeedsAValidSourceAndKey() throws Exception {
        Family f = registerFamily();
        mockMvc.perform(put("/api/extensions/tiles/{source}/{key}", "Plugs!", "noise")
                        .header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visible\": true}"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------ helpers

    private void pushPool(Family f) throws Exception {
        pushWidgets(f, "pool", """
                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "Running", "icon": "pool", "tone": "ok"},
                             {"key": "today", "title": "Ran today", "value": "3 h", "icon": "pool", "tone": "ok"}]}""");
    }

    private void pushPlugs(Family f) throws Exception {
        pushWidgets(f, "plugs", """
                {"widgets": [{"key": "noise", "title": "Noise machine", "value": "On", "icon": "plug", "tone": "ok",
                              "defaultVisible": false},
                             {"key": "lamp", "title": "Lamp", "value": "Off", "icon": "plug", "tone": "ok",
                              "defaultVisible": false}]}""");
    }

    private void pushWidgets(Family f, String source, String body) throws Exception {
        mockMvc.perform(put("/api/ext/sources/{source}/widgets", source)
                        .header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());
    }

    private void setVisible(Family f, String source, String key, boolean visible, String pass) throws Exception {
        mockMvc.perform(put("/api/extensions/tiles/{source}/{key}", source, key)
                        .header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visible\": " + visible + "}"))
                .andExpect(status().isNoContent());
    }

    private Family registerFamily() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Tile Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("tl_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String jwt = JsonPath.read(body, "$.data.token");
        String momId = JsonPath.read(body, "$.data.family.members[0].id");
        String issued = mockMvc.perform(post("/api/devices").header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Home lab\", \"deviceType\": \"AUTOMATION\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(put("/api/family/members/{id}/pin", momId).header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isNoContent());
        return new Family(jwt, JsonPath.read(issued, "$.data.token"), momId);
    }

    private String parentPass(Family f) throws Exception {
        String body = mockMvc.perform(post("/api/family/unlock").header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
    }
}
