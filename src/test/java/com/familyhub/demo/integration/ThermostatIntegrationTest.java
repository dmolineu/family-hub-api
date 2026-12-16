package com.familyhub.demo.integration;

import com.familyhub.demo.config.HomeAssistantProperties;
import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The thermostat through Home Assistant (user, 2026-12-15): anyone in the household may
 * look; changes need a parent, and stay within 55 to 72 °F for heating and 70 to 83 °F for cooling. Shares the Movie Night tests'
 * Spring context (same annotations), because the test database allows only so many.
 */
@SpringBootTest(properties = {MovieNightFakes.PLEX_URL, MovieNightFakes.PLEX_TOKEN,
        MovieNightFakes.SEERR_URL, MovieNightFakes.SEERR_KEY})
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovieNightFakes.class})
@ActiveProfiles("test")
class ThermostatIntegrationTest {
    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private HomeAssistantProperties properties;
    @Autowired
    private FakeThermostatClient thermostat;

    private record Household(String username, String jwt, String momId) {}

    private Household home;

    @BeforeEach
    void setUp() throws Exception {
        thermostat.reset();
        home = register(true);
        properties.setUrl("http://ha.test:8123");
        properties.setToken("ha-token");
        properties.setFamilyUsername(home.username());
    }

    @AfterEach
    void switchOff() {
        properties.setUrl("");
        properties.setToken("");
        properties.setFamilyUsername("");
    }

    @Test
    void anyoneInTheHouseholdMayLook() throws Exception {
        look(home)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.online").value(true))
                .andExpect(jsonPath("$.data.name").value("Hall Thermostat"))
                .andExpect(jsonPath("$.data.temperature").value(69.4))
                .andExpect(jsonPath("$.data.humidity").value(55))
                .andExpect(jsonPath("$.data.mode").value("heat"))
                .andExpect(jsonPath("$.data.action").value("heating"))
                .andExpect(jsonPath("$.data.target").value(71.0))
                .andExpect(jsonPath("$.data.heatMin").value(55.0))
                .andExpect(jsonPath("$.data.heatMax").value(72.0))
                .andExpect(jsonPath("$.data.coolMin").value(70.0))
                .andExpect(jsonPath("$.data.coolMax").value(83.0))
                .andExpect(jsonPath("$.data.modes", contains("auto", "heat", "cool", "off")))
                .andExpect(jsonPath("$.data.presets", contains("home", "away", "sleep")))
                .andExpect(jsonPath("$.data.rooms[0].name").value("Bedroom"))
                .andExpect(jsonPath("$.data.rooms[0].temperature").value(72.1));
        mockMvc.perform(get("/api/thermostat")).andExpect(status().is4xxClientError());
    }

    /** Anyone on the home network can register a family with no PIN, which would skip the parent check. */
    @Test
    void anotherFamilyHasNoThermostat() throws Exception {
        Household stranger = register(false);
        look(stranger)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.temperature").isEmpty());
        mockMvc.perform(change(stranger, "target", "{\"target\": 70}", null))
                .andExpect(status().isServiceUnavailable());
        assertThat(thermostat.sent).isEmpty();
    }

    @Test
    void offUntilItIsSetUp() throws Exception {
        properties.setToken("");
        look(home).andExpect(jsonPath("$.data.enabled").value(false));
    }

    @Test
    void aDeadConnectionIsOfflineNotAnError() throws Exception {
        thermostat.down = true;
        look(home)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.online").value(false));
    }

    @Test
    void everyChangeNeedsAParent() throws Exception {
        mockMvc.perform(change(home, "target", "{\"target\": 70}", null)).andExpect(status().isForbidden());
        mockMvc.perform(change(home, "mode", "{\"mode\": \"off\"}", "pp_made-up")).andExpect(status().isForbidden());
        mockMvc.perform(change(home, "preset", "{\"preset\": \"away\"}", null)).andExpect(status().isForbidden());
        assertThat(thermostat.sent).isEmpty();
    }

    @Test
    void aParentSetsTheTarget() throws Exception {
        mockMvc.perform(change(home, "target", "{\"target\": 68.5}", parentPass()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.target").value(68.5));
        assertThat(thermostat.sent).containsExactly("target 68.5");
    }

    /** The user's limits, 2026-12-15: 55 to 72 for heating, 70 to 83 for cooling. */
    @Test
    void heatingTakesFiftyFiveToSeventyTwo() throws Exception {
        String pass = parentPass();
        for (String bad : new String[]{"{\"target\": 54.9}", "{\"target\": 72.1}", "{\"target\": -5}", "{}",
                "{\"target\": null}", "{\"low\": 66, \"high\": 75}"}) {
            mockMvc.perform(change(home, "target", bad, pass)).andExpect(status().isBadRequest());
        }
        assertThat(thermostat.sent).isEmpty();
        mockMvc.perform(change(home, "target", "{\"target\": 55}", pass)).andExpect(status().isOk());
        mockMvc.perform(change(home, "target", "{\"target\": 72}", pass)).andExpect(status().isOk());
        assertThat(thermostat.sent).containsExactly("target 55.0", "target 72.0");
    }

    @Test
    void coolingTakesSeventyToEightyThree() throws Exception {
        thermostat.mode = "cool";
        String pass = parentPass();
        for (String bad : new String[]{"{\"target\": 69.9}", "{\"target\": 83.1}"}) {
            mockMvc.perform(change(home, "target", bad, pass))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Choose a temperature from 70 to 83 °F for cooling."));
        }
        mockMvc.perform(change(home, "target", "{\"target\": 70}", pass)).andExpect(status().isOk());
        mockMvc.perform(change(home, "target", "{\"target\": 83}", pass)).andExpect(status().isOk());
        assertThat(thermostat.sent).containsExactly("target 70.0", "target 83.0");
    }

    @Test
    void autoNeedsBothEndsInRangeAndApart() throws Exception {
        thermostat.mode = "auto";
        thermostat.target = null;
        thermostat.low = 66.0;
        thermostat.high = 75.0;
        String pass = parentPass();
        for (String bad : new String[]{"{\"low\": 54, \"high\": 75}", "{\"low\": 66, \"high\": 84}",
                "{\"low\": 73, \"high\": 80}", "{\"low\": 60, \"high\": 69}",
                "{\"low\": 75, \"high\": 66}", "{\"low\": 70, \"high\": 74}", "{\"low\": 66}", "{\"target\": 70}"}) {
            mockMvc.perform(change(home, "target", bad, pass)).andExpect(status().isBadRequest());
        }
        assertThat(thermostat.sent).isEmpty();
        mockMvc.perform(change(home, "target", "{\"low\": 68, \"high\": 73}", pass)).andExpect(status().isOk());
        assertThat(thermostat.sent).containsExactly("range 68.0 73.0");
    }

    /** A thermostat set up for a smaller gap than ecobee's usual 5 degrees keeps its own. */
    @Test
    void autoKeepsASmallerGapItAlreadyHas() throws Exception {
        thermostat.mode = "auto";
        thermostat.target = null;
        thermostat.low = 68.0;
        thermostat.high = 71.0;
        mockMvc.perform(change(home, "target", "{\"low\": 69, \"high\": 72}", parentPass()))
                .andExpect(status().isOk());
        assertThat(thermostat.sent).containsExactly("range 69.0 72.0");
    }

    @Test
    void offHasNoTarget() throws Exception {
        thermostat.mode = "off";
        mockMvc.perform(change(home, "target", "{\"target\": 70}", parentPass())).andExpect(status().isConflict());
        assertThat(thermostat.sent).isEmpty();
    }

    @Test
    void aParentSetsTheMode() throws Exception {
        String pass = parentPass();
        mockMvc.perform(change(home, "mode", "{\"mode\": \"cool\"}", pass))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("cool"));
        mockMvc.perform(change(home, "mode", "{\"mode\": \"dry\"}", pass)).andExpect(status().isBadRequest());
        mockMvc.perform(change(home, "mode", "{}", pass)).andExpect(status().isBadRequest());
        assertThat(thermostat.sent).containsExactly("mode cool");
    }

    @Test
    void aParentPicksHomeAwaySleepOrTheSchedule() throws Exception {
        String pass = parentPass();
        mockMvc.perform(change(home, "preset", "{\"preset\": \"away\"}", pass)).andExpect(status().isOk());
        mockMvc.perform(change(home, "preset", "{\"preset\": \"schedule\"}", pass)).andExpect(status().isOk());
        mockMvc.perform(change(home, "preset", "{\"preset\": \"away_indefinitely\"}", pass))
                .andExpect(status().isBadRequest());
        assertThat(thermostat.sent).containsExactly("preset away", "schedule");
    }

    @Test
    void aChangeItCannotTakeSaysSo() throws Exception {
        String pass = parentPass();
        thermostat.online = false;
        mockMvc.perform(change(home, "target", "{\"target\": 70}", pass)).andExpect(status().isServiceUnavailable());
        thermostat.down = true;
        mockMvc.perform(change(home, "mode", "{\"mode\": \"off\"}", pass)).andExpect(status().isServiceUnavailable());
        assertThat(thermostat.sent).isEmpty();
    }

    private ResultActions look(Household who) throws Exception {
        return mockMvc.perform(get("/api/thermostat").header("Authorization", "Bearer " + who.jwt()));
    }

    private static MockHttpServletRequestBuilder change(Household who, String what, String body, String pass) {
        MockHttpServletRequestBuilder request = post("/api/thermostat/" + what)
                .header("Authorization", "Bearer " + who.jwt())
                .contentType(MediaType.APPLICATION_JSON).content(body);
        return pass == null ? request : request.header("X-Parent-Pass", pass);
    }

    private Household register(boolean withPin) throws Exception {
        String username = "th_" + UUID.randomUUID().toString().substring(0, 8);
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Warm Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted(username, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String jwt = JsonPath.read(body, "$.data.token");
        String momId = JsonPath.read(body, "$.data.family.members[0].id");
        if (withPin) {
            mockMvc.perform(put("/api/family/members/{id}/pin", momId).header("Authorization", "Bearer " + jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                    .andExpect(status().isNoContent());
        }
        return new Household(username, jwt, momId);
    }

    private String parentPass() throws Exception {
        String body = mockMvc.perform(post("/api/family/unlock").header("Authorization", "Bearer " + home.jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + home.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
    }
}
