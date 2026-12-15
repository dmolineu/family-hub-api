package com.familyhub.demo.integration;

import com.familyhub.demo.config.MovableClockConfig;
import com.familyhub.demo.config.MovableClockConfig.MovableClock;
import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * At most an hour of play at a time, and adding time when it runs out (user, 2026-12-14):
 * no session runs with no end any more, so a forgotten one closes itself. A kid adds time
 * with their own points and no PIN; a parent's PIN gives time free (a kid's, or the
 * parent's own). Time can be added while the session runs or up to five minutes after
 * its end, while the game waits paused on the screen.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@ActiveProfiles("test")
class GameTimeIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovableClock clock;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void everySessionIsAtMostAnHourAndNoneRunsWithNoEnd() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        saveSettings(f, "\"maxPointsPerSession\": 100");

        start(f, f.momId(), 61)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("60 minutes")));
        start(f, f.mayaId(), 62).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"unlimited\": true, \"approverMemberId\": \"%s\", \"pin\": \"%s\"}"
                                .formatted(f.momId(), f.momId(), MOM_PIN)))
                .andExpect(status().isBadRequest());

        start(f, f.momId(), 60).andExpect(status().isCreated()).andExpect(jsonPath("$.data.endsAt").exists());
        start(f, f.mayaId(), 60).andExpect(status().isCreated());
    }

    @Test
    void aKidAddsTimeWithTheirOwnPointsWhenItRunsOut() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String id = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));

        clock.advance(Duration.ofMinutes(10).plusSeconds(30));
        Instant timeUp = clock.instant();
        extend(f, id, 10, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.minutes").value(20))
                .andExpect(jsonPath("$.data.points").value(10))
                // From now, not from the old end: the paused wait isn't charged.
                .andExpect(jsonPath("$.data.endsAt").value(timeUp.plus(Duration.ofMinutes(10)).toString()));

        assertThat(points(f, f.mayaId())).isEqualTo(10);
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(id));
        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unlock(f.momId())))
                .andExpect(jsonPath("$.data[0].kind").value("GAMES"))
                .andExpect(jsonPath("$.data[0].choreTitle").value("Games, 10 more min"))
                .andExpect(jsonPath("$.data[0].points").value(-5));
    }

    @Test
    void timeAddedBeforeTheEndGoesOnAfterIt() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String body = start(f, f.mayaId(), 10).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Instant endsAt = Instant.parse(JsonPath.read(body, "$.data.endsAt"));

        clock.advance(Duration.ofMinutes(8));
        extend(f, JsonPath.read(body, "$.data.id"), 4, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.endsAt").value(endsAt.plus(Duration.ofMinutes(4)).toString()));
    }

    @Test
    void addedTimeFollowsTheKidsRules() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 9);
        String id = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        clock.advance(Duration.ofMinutes(10));

        extend(f, id, 5, null).andExpect(status().isBadRequest());
        extend(f, id, 62, null).andExpect(status().isBadRequest());
        extend(f, id, 32, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("at most 15 points")));
        extend(f, id, 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Maya has 4 points")));

        saveSettings(f, "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 14");
        extend(f, id, 6, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KID_LIMIT"));
        extend(f, id, 4, null).andExpect(status().isOk());
    }

    @Test
    void aParentsPinGivesAKidTimeFreePastTheLimits() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 5);
        String id = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        saveSettings(f, "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 10");
        clock.advance(Duration.ofMinutes(10));

        extend(f, id, 20, "0000").andExpect(status().isForbidden());
        extend(f, id, 20, MOM_PIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.minutes").value(30))
                .andExpect(jsonPath("$.data.points").value(5));
        assertThat(points(f, f.mayaId())).isZero();
        // A gift is still at most an hour, but needn't be whole blocks.
        extend(f, id, 61, MOM_PIN).andExpect(status().isBadRequest());
        extend(f, id, 7, MOM_PIN).andExpect(status().isOk());
    }

    @Test
    void aParentAddsToTheirOwnGameWithTheirPin() throws Exception {
        Family f = familyWithAKid();
        String id = id(start(f, f.momId(), 30).andExpect(status().isCreated()));
        clock.advance(Duration.ofMinutes(30));

        extend(f, id, 15, null).andExpect(status().isForbidden());
        extend(f, id, 15, MOM_PIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.minutes").value(45))
                .andExpect(jsonPath("$.data.points").value(0));
    }

    @Test
    void timeCanBeAddedOnlyUntilFiveMinutesAfterTheEnd() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 50);
        String late = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        extend(f, late, 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Time's up")));

        String stopped = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        mockMvc.perform(post("/api/games/sessions/{id}/end", stopped).header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(status().isNoContent());
        extend(f, stopped, 10, null).andExpect(status().isConflict());
        assertThat(points(f, f.mayaId())).isEqualTo(40);
    }

    @Test
    void parentsCanSwitchAddingTimeOff() throws Exception {
        // User, 2026-12-14: with it off, a game just ends when its time is up.
        Family f = familyWithAKid();
        give(f, f.mayaId(), 50);
        mockMvc.perform(get("/api/games/settings").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.addTimeEnabled").value(true));
        saveSettings(f, "\"addTimeEnabled\": false");
        mockMvc.perform(get("/api/games/settings").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.addTimeEnabled").value(false));

        String id = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        clock.advance(Duration.ofMinutes(10));
        extend(f, id, 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("switched off")));
        extend(f, id, 10, MOM_PIN).andExpect(status().isConflict());
        assertThat(points(f, f.mayaId())).isEqualTo(45);

        // The family backup keeps the switch.
        String pass = JsonPath.read(mockMvc.perform(post("/api/family/unlock").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(unlock(f.momId())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.pass");
        mockMvc.perform(get("/api/backup").header("Authorization", auth(f)).header("X-Parent-Pass", pass))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameSettings.addTimeEnabled").value(false));
    }

    @Test
    void anotherFamilysSessionCannotBeExtended() throws Exception {
        Family f = familyWithAKid();
        Family other = familyWithAKid();
        give(f, f.mayaId(), 20);
        String id = id(start(f, f.mayaId(), 10).andExpect(status().isCreated()));
        extend(other, id, 10, null).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private record Family(String token, String momId, String mayaId) {}

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Time Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("gt_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data.family.members[*].id");
        Family f = new Family(JsonPath.read(body, "$.data.token"), ids.get(0), ids.get(1));
        mockMvc.perform(put("/api/family/members/{id}/role", f.mayaId()).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"KID\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/family/members/{id}/pin", f.momId()).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isNoContent());
        return f;
    }

    private void give(Family f, String memberId, int points) throws Exception {
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"approverMemberId": "%s", "pin": "%s", "memberId": "%s", "points": %d}"""
                                .formatted(f.momId(), MOM_PIN, memberId, points)))
                .andExpect(status().isOk());
    }

    /** Starts a session; a parent's own game carries Mom's PIN, as the screen sends it. */
    private ResultActions start(Family f, String memberId, int minutes) throws Exception {
        String pin = memberId.equals(f.momId())
                ? ", \"approverMemberId\": \"%s\", \"pin\": \"%s\"".formatted(f.momId(), MOM_PIN)
                : "";
        return mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\": \"%s\", \"minutes\": %d%s}".formatted(memberId, minutes, pin)));
    }

    /** Adds time; with a PIN it is Mom's, which makes the time free. */
    private ResultActions extend(Family f, String id, int minutes, String momPin) throws Exception {
        String pin = momPin == null ? ""
                : ", \"approverMemberId\": \"%s\", \"pin\": \"%s\"".formatted(f.momId(), momPin);
        return mockMvc.perform(post("/api/games/sessions/{id}/extend", id).header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minutes\": %d%s}".formatted(minutes, pin)));
    }

    private void saveSettings(Family f, String fields) throws Exception {
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\", %s}"
                                .formatted(f.momId(), MOM_PIN, fields)))
                .andExpect(status().isOk());
    }

    private static String id(ResultActions created) throws Exception {
        return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private static String unlock(String parentId) {
        return "{\"approverMemberId\": \"" + parentId + "\", \"pin\": \"" + MOM_PIN + "\"}";
    }

    private String auth(Family f) {
        return "Bearer " + f.token();
    }

    private int points(Family f, String memberId) throws Exception {
        String body = mockMvc.perform(get("/api/chores/points").header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString();
        List<Integer> values = JsonPath.read(body, "$.data[?(@.memberId == '" + memberId + "')].points");
        return values.getFirst();
    }
}
