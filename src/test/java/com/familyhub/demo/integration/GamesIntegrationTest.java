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

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
 * Play time bought with points: 1 point per 2 minutes by default, limits a parent can
 * switch on (allowed hours, a daily cap, chores first, a PIN to start), none of which
 * apply to parents.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class GamesIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void settingsStartOnWithOnePointPerTwoMinutesAndNoLimits() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(get("/api/games/settings").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.pointsPerBlock").value(1))
                .andExpect(jsonPath("$.data.blockMinutes").value(2))
                .andExpect(jsonPath("$.data.allowedHoursEnabled").value(false))
                .andExpect(jsonPath("$.data.dailyCapEnabled").value(false))
                .andExpect(jsonPath("$.data.choresFirst").value(false))
                .andExpect(jsonPath("$.data.pinToStart").value(false))
                .andExpect(jsonPath("$.data.maxPointsPerSession").value(15));
    }

    @Test
    void aKidBuysPlayTimeAndThePointsAreSpentInTheLog() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);

        String body = start(f, f.mayaId(), 30, "memory-match")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data.minutes").value(30))
                .andExpect(jsonPath("$.data.points").value(15))
                .andExpect(jsonPath("$.data.game").value("memory-match"))
                .andExpect(jsonPath("$.data.endsAt").exists())
                .andReturn().getResponse().getContentAsString();
        String sessionId = JsonPath.read(body, "$.data.id");

        assertThat(points(f, f.mayaId())).isEqualTo(5);
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(sessionId));
        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unlock(f.momId(), MOM_PIN)))
                .andExpect(jsonPath("$.data[0].kind").value("GAMES"))
                .andExpect(jsonPath("$.data[0].choreTitle").value("Games, 30 min"))
                .andExpect(jsonPath("$.data[0].points").value(-15));

        // One session at a time; ending early refunds nothing (requires player or parent pass).
        start(f, f.mayaId(), 2, null).andExpect(status().isConflict());
        mockMvc.perform(post("/api/games/sessions/{id}/end", sessionId).header("Authorization", auth(f)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/games/sessions/{id}/end", sessionId).header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
        assertThat(points(f, f.mayaId())).isEqualTo(5);
    }

    @Test
    void timeIsSoldInWholeBlocksAndOnlyWithEnoughFreePoints() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 4);

        start(f, f.mayaId(), 5, null).andExpect(status().isBadRequest());
        start(f, f.mayaId(), 0, null).andExpect(status().isBadRequest());
        start(f, f.mayaId(), 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Maya has 4 points")));
        start(f, f.mayaId(), 8, null).andExpect(status().isCreated());
        assertThat(points(f, f.mayaId())).isZero();
    }

    @Test
    void aKidSpendsAtMostFifteenPointsASessionButParentsHaveNoLimit() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        give(f, f.momId(), 100);

        start(f, f.mayaId(), 32, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("at most 15 points")));
        start(f, f.mayaId(), 4, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.points").value(2));
        start(f, f.momId(), 60, null).andExpect(status().isCreated());

        saveSettings(f, "\"maxPointsPerSession\": 20");
        mockMvc.perform(get("/api/games/settings").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.maxPointsPerSession").value(20));
    }

    @Test
    void parentsPlayFreeAndStillShowInTheLog() throws Exception {
        Family f = familyWithAKid();

        start(f, f.momId(), 90, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.points").value(0));
        assertThat(points(f, f.momId())).isZero();
        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unlock(f.momId(), MOM_PIN)))
                .andExpect(jsonPath("$.data[0].kind").value("GAMES"))
                .andExpect(jsonPath("$.data[0].memberName").value("Mom"))
                .andExpect(jsonPath("$.data[0].points").value(0));
    }

    @Test
    void parentsPlayAnyLengthOrWithNoLimit() throws Exception {
        Family f = familyWithAKid();

        // Any number of minutes: not whole 2-minute blocks, and past the kids' 180.
        for (int minutes : new int[] {15, 7, 600}) {
            String id = JsonPath.read(start(f, f.momId(), minutes, null)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.minutes").value(minutes))
                    .andReturn().getResponse().getContentAsString(), "$.data.id");
            endSession(f, id);
        }
        start(f, f.momId(), 0, null).andExpect(status().isBadRequest());

        // No limit: no end time; it runs until someone stops it.
        String open = JsonPath.read(mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"unlimited\": true, \"approverMemberId\": \"%s\", \"pin\": \"%s\"}"
                                .formatted(f.momId(), f.momId(), MOM_PIN)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.endsAt").doesNotExist())
                .andExpect(jsonPath("$.data.points").value(0))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(open));
        endSession(f, open);
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void aParentsOwnGameNeedsTheirPinSoKidsCantPlayFreeAsAParent() throws Exception {
        // The user, 2026-12-09: parents play free, so a kid tapping a parent's name
        // must not get free time. Kids themselves need no PIN while pinToStart is off.
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        String noPin = "{\"memberId\": \"%s\", \"minutes\": 30}".formatted(f.momId());
        String wrongPin = "{\"memberId\": \"%s\", \"minutes\": 30, \"approverMemberId\": \"%s\", \"pin\": \"0000\"}"
                .formatted(f.momId(), f.momId());
        for (String body : new String[] {noPin, wrongPin}) {
            mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/games/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));

        start(f, f.momId(), 30, null).andExpect(status().isCreated());
        start(f, f.mayaId(), 10, null).andExpect(status().isCreated());
    }

    @Test
    void kidsStillBuyWholeBlocksAndNeverPlayWithNoLimit() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        start(f, f.mayaId(), 15, null).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"unlimited\": true}".formatted(f.mayaId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("parent")));
        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\"}".formatted(f.mayaId())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changingTheSettingsNeedsAParentsPin() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settings(f.momId(), "0000", "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 30")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settings(f.mayaId(), MOM_PIN, "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 30")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settings(f.momId(), MOM_PIN, "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 30, "
                                + "\"pointsPerBlock\": 2, \"blockMinutes\": 5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dailyCapEnabled").value(true))
                .andExpect(jsonPath("$.data.dailyCapMinutes").value(30))
                .andExpect(jsonPath("$.data.pointsPerBlock").value(2))
                .andExpect(jsonPath("$.data.blockMinutes").value(5));
    }

    @Test
    void theDailyCapCountsTodaysSessionsForKidsOnly() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        give(f, f.momId(), 100);
        saveSettings(f, "\"dailyCapEnabled\": true, \"dailyCapMinutes\": 30");

        String first = JsonPath.read(start(f, f.mayaId(), 20, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        endSession(f, first);
        start(f, f.mayaId(), 12, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("10 more minutes")));
        start(f, f.mayaId(), 10, null).andExpect(status().isCreated());

        // Parents have no limits.
        start(f, f.momId(), 60, null).andExpect(status().isCreated());
    }

    @Test
    void allowedHoursKeepKidsOutsideTheWindowButNotParents() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        give(f, f.momId(), 100);
        LocalTime now = LocalTime.now(ZoneId.of("America/Los_Angeles"));
        String closedFrom = now.plusHours(2).format(HH_MM);
        String closedUntil = now.plusHours(3).format(HH_MM);
        saveSettings(f, "\"allowedHoursEnabled\": true, \"allowedFrom\": \"%s\", \"allowedUntil\": \"%s\""
                .formatted(closedFrom, closedUntil));

        start(f, f.mayaId(), 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Games open at")));
        start(f, f.momId(), 10, null).andExpect(status().isCreated());

        // A window around now lets her play.
        saveSettings(f, "\"allowedHoursEnabled\": true, \"allowedFrom\": \"%s\", \"allowedUntil\": \"%s\""
                .formatted(now.minusHours(1).format(HH_MM), now.plusHours(2).format(HH_MM)));
        start(f, f.mayaId(), 10, null).andExpect(status().isCreated());
    }

    @Test
    void choresFirstWaitsForTodaysChoresAndAPinToStartNeedsAParent() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        String pass = parentPass(f);
        String chore = JsonPath.read(mockMvc.perform(post("/api/chores/templates").header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Tidy room", "assignedToMemberIds": ["%s"], "cadence": "DAILY",
                                 "activeFrom": "2026-01-01", "points": 1}""".formatted(f.mayaId())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        saveSettings(f, "\"choresFirst\": true, \"pinToStart\": true");

        start(f, f.mayaId(), 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("chores")));

        String today = JsonPath.read(mockMvc.perform(get("/api/chores/board").header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString(), "$.data.today.periodStartDate");
        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", chore)
                        .header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\": \"TODAY\", \"periodStartDate\": \"" + today + "\"}"))
                .andExpect(status().isOk());

        // Chores done (waiting for approval counts); now the PIN is what's missing.
        start(f, f.mayaId(), 10, null)
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "minutes": 10, "approverMemberId": "%s", "pin": "%s"}"""
                                .formatted(f.mayaId(), f.momId(), MOM_PIN)))
                .andExpect(status().isCreated());
    }

    @Test
    void aParentsPinLetsAKidPlayAnywayPastChoresTheDailyCapAndTheHours() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        String pass = parentPass(f);
        mockMvc.perform(post("/api/chores/templates").header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Tidy room", "assignedToMemberIds": ["%s"], "cadence": "DAILY",
                                 "activeFrom": "2026-01-01", "points": 1}""".formatted(f.mayaId())))
                .andExpect(status().isCreated());
        LocalTime now = LocalTime.now(ZoneId.of("America/Los_Angeles"));
        saveSettings(f, ("\"choresFirst\": true, \"dailyCapEnabled\": true, \"dailyCapMinutes\": 10, "
                + "\"allowedHoursEnabled\": true, \"allowedFrom\": \"%s\", \"allowedUntil\": \"%s\"")
                .formatted(now.plusHours(2).format(HH_MM), now.plusHours(3).format(HH_MM)));

        // Each of the three says no with a code the screen offers "Play anyway" for.
        start(f, f.mayaId(), 10, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KID_LIMIT"));

        // The override needs a real parent's right PIN; a kid can't approve herself.
        startAnyway(f, f.mayaId(), 10, f.momId(), null).andExpect(status().isForbidden());
        startAnyway(f, f.mayaId(), 10, f.momId(), "0000").andExpect(status().isForbidden());
        startAnyway(f, f.mayaId(), 10, f.mayaId(), MOM_PIN).andExpect(status().isForbidden());

        // Hours closed, chores left: Mom's PIN lets her play anyway.
        String first = JsonPath.read(startAnyway(f, f.mayaId(), 10, f.momId(), MOM_PIN)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        endSession(f, first);

        // The cap is now used up as well; the PIN still lets her play.
        startAnyway(f, f.mayaId(), 10, f.momId(), MOM_PIN).andExpect(status().isCreated());
    }

    @Test
    void playingAnywayStillCostsPoints() throws Exception {
        Family f = familyWithAKid();
        saveSettings(f, "\"choresFirst\": true");
        startAnyway(f, f.mayaId(), 10, f.momId(), MOM_PIN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("points free")))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void gamesSwitchedOffSellNothing() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 100);
        saveSettings(f, "\"enabled\": false");
        start(f, f.mayaId(), 10, null).andExpect(status().isConflict());
    }

    @Test
    void anotherFamilysMembersAndSessionsAreOffLimits() throws Exception {
        Family f = familyWithAKid();
        Family other = familyWithAKid();
        give(f, f.mayaId(), 100);
        start(other, f.mayaId(), 10, null).andExpect(status().isNotFound());
        String mine = JsonPath.read(start(f, f.mayaId(), 10, null).andReturn().getResponse().getContentAsString(),
                "$.data.id");
        mockMvc.perform(post("/api/games/sessions/{id}/end", mine).header("Authorization", auth(other)))
                .andExpect(status().isNotFound());
    }

    // ----------------------------------------------------------------- helpers

    private record Family(String token, String momId, String mayaId) {}

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Games Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("gm_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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
    private org.springframework.test.web.servlet.ResultActions start(Family f, String memberId, int minutes,
                                                                     String game) throws Exception {
        String pin = memberId.equals(f.momId())
                ? ", \"approverMemberId\": \"%s\", \"pin\": \"%s\"".formatted(f.momId(), MOM_PIN)
                : "";
        return mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\": \"%s\", \"minutes\": %d, \"game\": %s%s}"
                        .formatted(memberId, minutes, game == null ? "null" : "\"" + game + "\"", pin)));
    }

    /** A kid's session a parent lets go ahead past the kids' limits ("Play anyway"). */
    private org.springframework.test.web.servlet.ResultActions startAnyway(Family f, String memberId, int minutes,
                                                                           String approverId, String pin)
            throws Exception {
        return mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"memberId": "%s", "minutes": %d, "parentOverride": true,
                         "approverMemberId": "%s", "pin": %s}"""
                        .formatted(memberId, minutes, approverId, pin == null ? "null" : "\"" + pin + "\"")));
    }

    private String parentPass(Family f) throws Exception {
        String body = mockMvc.perform(post("/api/family/unlock").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unlock(f.momId(), MOM_PIN)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
    }

    private void endSession(Family f, String id) throws Exception {
        mockMvc.perform(post("/api/games/sessions/{id}/end", id).header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isNoContent());
    }

    private void saveSettings(Family f, String fields) throws Exception {
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settings(f.momId(), MOM_PIN, fields)))
                .andExpect(status().isOk());
    }

    private static String settings(String approverId, String pin, String fields) {
        return "{\"approverMemberId\": \"%s\", \"pin\": \"%s\", %s}".formatted(approverId, pin, fields);
    }

    private static String unlock(String parentId, String pin) {
        return "{\"approverMemberId\": \"" + parentId + "\", \"pin\": \"" + pin + "\"}";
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
