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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Learn (plan PLAN-2026-12-13-learn-sites.md): a parent-managed list of sites, free by
 * default with a switch to make it cost points at its own rate, a daily limit per kid
 * (30 minutes unless a parent changes it), and Learn time counted apart from game time.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class LearnIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    // ------------------------------------------------------------ settings

    @Test
    void settingsStartFreeWithAThirtyMinuteDailyLimit() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(get("/api/learn/settings").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.costsPoints").value(false))
                .andExpect(jsonPath("$.data.pointsPerBlock").value(1))
                .andExpect(jsonPath("$.data.blockMinutes").value(5))
                .andExpect(jsonPath("$.data.dailyCapEnabled").value(true))
                .andExpect(jsonPath("$.data.dailyCapMinutes").value(30))
                .andExpect(jsonPath("$.data.memberLimits", hasSize(0)));
    }

    @Test
    void aParentChangesTheRateAndAKidsOwnLimit() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(put("/api/learn/settings").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"costsPoints": true, "pointsPerBlock": 2, "blockMinutes": 10,
                                 "memberLimits": [{"memberId": "%s", "dailyMinutes": 45}]}"""
                                .formatted(f.mayaId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.costsPoints").value(true))
                .andExpect(jsonPath("$.data.pointsPerBlock").value(2))
                .andExpect(jsonPath("$.data.blockMinutes").value(10))
                .andExpect(jsonPath("$.data.dailyCapMinutes").value(30))
                .andExpect(jsonPath("$.data.memberLimits", hasSize(1)))
                .andExpect(jsonPath("$.data.memberLimits[0].memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data.memberLimits[0].dailyMinutes").value(45));

        // An empty list takes every kid back to the family's limit.
        saveSettings(f, "\"memberLimits\": []");
        mockMvc.perform(get("/api/learn/settings").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data.memberLimits", hasSize(0)))
                .andExpect(jsonPath("$.data.costsPoints").value(true));
    }

    @Test
    void settingsNeedAParentsUnlock() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(put("/api/learn/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"costsPoints\": true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aKidsLimitMustBelongToTheFamily() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(put("/api/learn/settings").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberLimits\": [{\"memberId\": \"%s\", \"dailyMinutes\": 20}]}"
                                .formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ sites

    @Test
    void aParentAddsEditsAndRemovesASite() throws Exception {
        Family f = familyWithAKid();
        String id = addSite(f, "Scratch", "https://scratch.mit.edu/projects/editor/", "[\"" + f.mayaId() + "\"]");

        mockMvc.perform(get("/api/learn/sites").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].title").value("Scratch"))
                .andExpect(jsonPath("$.data[0].url").value("https://scratch.mit.edu/projects/editor/"))
                .andExpect(jsonPath("$.data[0].category").value("Coding"))
                .andExpect(jsonPath("$.data[0].icon").value("🐱"))
                .andExpect(jsonPath("$.data[0].kind").value("LINK"))
                .andExpect(jsonPath("$.data[0].enabled").value(true))
                .andExpect(jsonPath("$.data[0].memberIds[0]").value(f.mayaId()));

        mockMvc.perform(put("/api/learn/sites/{id}", id).header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Scratch editor", "url": "https://scratch.mit.edu/projects/editor/",
                                 "category": "Coding", "icon": "🐱", "enabled": false, "memberIds": []}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Scratch editor"))
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.memberIds", hasSize(0)));

        mockMvc.perform(delete("/api/learn/sites/{id}", id).header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/learn/sites").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void sitesAreListedInTheParentsOrder() throws Exception {
        Family f = familyWithAKid();
        addSite(f, "PBS Kids", "https://pbskids.org/games", "[]");
        addSite(f, "Code.org", "https://code.org/", "[]");
        mockMvc.perform(get("/api/learn/sites").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data[0].title").value("PBS Kids"))
                .andExpect(jsonPath("$.data[1].title").value("Code.org"));
    }

    @Test
    void changingSitesNeedsAParentsUnlock() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(post("/api/learn/sites").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(site("Scratch", "https://scratch.mit.edu/", "[]")))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyWebAddressesAreAccepted() throws Exception {
        Family f = familyWithAKid();
        for (String url : List.of("javascript:alert(1)", "file:///etc/passwd", "scratch.mit.edu", "")) {
            mockMvc.perform(post("/api/learn/sites").header("Authorization", auth(f))
                            .header("X-Parent-Pass", parentPass(f))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(site("Bad", url, "[]")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void aSiteNeedsATitle() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(post("/api/learn/sites").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(site(" ", "https://code.org/", "[]")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aSitesMembersMustBelongToTheFamily() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(post("/api/learn/sites").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(site("Scratch", "https://scratch.mit.edu/", "[\"" + UUID.randomUUID() + "\"]")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherFamilysSiteIsNotFound() throws Exception {
        Family f = familyWithAKid();
        Family other = familyWithAKid();
        String id = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        mockMvc.perform(delete("/api/learn/sites/{id}", id).header("Authorization", auth(other))
                        .header("X-Parent-Pass", parentPass(other)))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ sessions

    @Test
    void learnIsFreeByDefaultAndKeepsTheKidsPoints() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 10);
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");

        start(f, f.mayaId(), siteId, 20)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data.siteId").value(siteId))
                .andExpect(jsonPath("$.data.siteTitle").value("Scratch"))
                .andExpect(jsonPath("$.data.siteUrl").value("https://scratch.mit.edu/"))
                .andExpect(jsonPath("$.data.minutes").value(20))
                .andExpect(jsonPath("$.data.points").value(0))
                .andExpect(jsonPath("$.data.endsAt").exists());
        assertThat(points(f, f.mayaId())).isEqualTo(10);
        mockMvc.perform(get("/api/learn/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void aKidStopsAtTheDailyLimit() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        String first = JsonPath.read(start(f, f.mayaId(), siteId, 20).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        // Stopped at once: it counts as 1 minute (minutes used, rounded up), not 20.
        endOwn(f, first, f.mayaId());
        start(f, f.mayaId(), siteId, 30)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("29 more minutes of Learn today")));
        start(f, f.mayaId(), siteId, 29).andExpect(status().isCreated());
    }

    @Test
    void comingBackEarlyCountsOnlyTheMinutesUsedRoundedUp() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        String id = JsonPath.read(start(f, f.mayaId(), siteId, 20)
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        endOwn(f, id, f.mayaId());
        mockMvc.perform(get("/api/learn/today").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].usedMinutes".formatted(f.mayaId())).value(1))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].limitMinutes".formatted(f.mayaId())).value(30));
    }

    @Test
    void aRunningSessionHoldsAllItsMinutes() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        start(f, f.mayaId(), siteId, 20).andExpect(status().isCreated());
        mockMvc.perform(get("/api/learn/today").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].usedMinutes".formatted(f.mayaId())).value(20));
    }

    @Test
    void todayShowsEachKidsOwnLimitAndNoneForParents() throws Exception {
        Family f = familyWithAKid();
        saveSettings(f, "\"memberLimits\": [{\"memberId\": \"%s\", \"dailyMinutes\": 45}]".formatted(f.mayaId()));
        mockMvc.perform(get("/api/learn/today").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].limitMinutes".formatted(f.mayaId())).value(45))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].usedMinutes".formatted(f.mayaId())).value(0))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].limitMinutes".formatted(f.momId())).value(
                        org.hamcrest.Matchers.contains((Object) null)));

        saveSettings(f, "\"dailyCapEnabled\": false");
        mockMvc.perform(get("/api/learn/today").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data[?(@.memberId == '%s')].limitMinutes".formatted(f.mayaId())).value(
                        org.hamcrest.Matchers.contains((Object) null)));
    }

    @Test
    void aKidsOwnLimitReplacesTheFamilyLimit() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"memberLimits\": [{\"memberId\": \"%s\", \"dailyMinutes\": 60}]".formatted(f.mayaId()));
        start(f, f.mayaId(), siteId, 45).andExpect(status().isCreated());
    }

    @Test
    void noLimitWhenAParentSwitchesItOff() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"dailyCapEnabled\": false");
        start(f, f.mayaId(), siteId, 120).andExpect(status().isCreated());
    }

    @Test
    void learnTimeIsCountedApartFromGameTime() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"approverMemberId": "%s", "pin": "%s", "dailyCapEnabled": true,
                                 "dailyCapMinutes": 30}""".formatted(f.momId(), MOM_PIN)))
                .andExpect(status().isOk());
        String gameId = JsonPath.read(mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"minutes\": 30}".formatted(f.mayaId())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mockMvc.perform(post("/api/games/sessions/{id}/end", gameId).header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(status().isNoContent());

        // Games used all 30 of their minutes; Learn still has its own 30.
        start(f, f.mayaId(), siteId, 30).andExpect(status().isCreated());
        // And games are still stopped by their own cap, not by anything Learn did.
        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"minutes\": 2}".formatted(f.mayaId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("game time")));
    }

    @Test
    void usingUpLearnLeavesGameTimeAlone() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        mockMvc.perform(put("/api/games/settings").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"approverMemberId": "%s", "pin": "%s", "dailyCapEnabled": true,
                                 "dailyCapMinutes": 30}""".formatted(f.momId(), MOM_PIN)))
                .andExpect(status().isOk());
        String learnId = JsonPath.read(start(f, f.mayaId(), siteId, 30).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        endOwn(f, learnId, f.mayaId());

        mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"minutes\": 30}".formatted(f.mayaId())))
                .andExpect(status().isCreated());
    }

    @Test
    void parentPinLiftsDailyLimitForAKid() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"dailyCapMinutes\": 1");
        String firstId = JsonPath.read(start(f, f.mayaId(), siteId, 1).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        endOwn(f, firstId, f.mayaId());

        // Without parent override, Maya is blocked by KID_LIMIT.
        start(f, f.mayaId(), siteId, 15)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KID_LIMIT"));

        // With parentOverride + Mom's PIN, Maya gets 15 more minutes.
        mockMvc.perform(post("/api/learn/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "siteId": "%s", "minutes": 15,
                                 "parentOverride": true, "approverMemberId": "%s", "pin": "%s"}"""
                                .formatted(f.mayaId(), siteId, f.momId(), MOM_PIN)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.minutes").value(15));
    }

    @Test
    void parentOverrideNeedsValidParentPin() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");

        // Missing PIN -> 403
        mockMvc.perform(post("/api/learn/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "siteId": "%s", "minutes": 15,
                                 "parentOverride": true}"""
                                .formatted(f.mayaId(), siteId)))
                .andExpect(status().isForbidden());

        // Wrong PIN -> 403
        mockMvc.perform(post("/api/learn/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "siteId": "%s", "minutes": 15,
                                 "parentOverride": true, "approverMemberId": "%s", "pin": "9999"}"""
                                .formatted(f.mayaId(), siteId, f.momId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenLearnCostsPointsItUsesItsOwnRate() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 10);
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"costsPoints\": true, \"pointsPerBlock\": 2, \"blockMinutes\": 10");

        start(f, f.mayaId(), siteId, 15)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("blocks of 10 minutes")));
        start(f, f.mayaId(), siteId, 20)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.points").value(4));
        assertThat(points(f, f.mayaId())).isEqualTo(6);

        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(jsonPath("$.data[0].kind").value("LEARN"))
                .andExpect(jsonPath("$.data[0].choreTitle").value("Learn: Scratch, 20 min"))
                .andExpect(jsonPath("$.data[0].points").value(-4));
    }

    @Test
    void aKidWithoutEnoughPointsCannotStartPaidLearn() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 1);
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"costsPoints\": true, \"pointsPerBlock\": 2, \"blockMinutes\": 10");
        start(f, f.mayaId(), siteId, 10)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("1 points free")));
    }

    @Test
    void aSiteNotTurnedOnForTheKidCannotBeOpened() throws Exception {
        Family f = familyWithAKid();
        String forMom = addSite(f, "Duolingo", "https://www.duolingo.com/", "[\"" + f.momId() + "\"]");
        start(f, f.mayaId(), forMom, 10).andExpect(status().isConflict());
    }

    @Test
    void aSwitchedOffSiteCannotBeOpened() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        mockMvc.perform(put("/api/learn/sites/{id}", siteId).header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Scratch", "url": "https://scratch.mit.edu/", "category": "Coding",
                                 "icon": "🐱", "enabled": false, "memberIds": []}"""))
                .andExpect(status().isOk());
        start(f, f.mayaId(), siteId, 10).andExpect(status().isConflict());
    }

    @Test
    void nothingOpensWhenLearnIsSwitchedOff() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        saveSettings(f, "\"enabled\": false");
        start(f, f.mayaId(), siteId, 10)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Learn is switched off")));
    }

    @Test
    void oneLearnSessionAtATime() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        start(f, f.mayaId(), siteId, 10).andExpect(status().isCreated());
        start(f, f.mayaId(), siteId, 10)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("already")));
    }

    @Test
    void aParentNeedsTheirOwnPinAndHasNoLimit() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        start(f, f.momId(), siteId, 90).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/learn/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"siteId\": \"%s\", \"minutes\": 90, \"pin\": \"%s\"}"
                                .formatted(f.momId(), siteId, MOM_PIN)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.points").value(0));
    }

    @Test
    void aKidEndsTheirOwnSessionButNotSomeoneElses() throws Exception {
        Family f = familyWithAKid();
        String siteId = addSite(f, "Scratch", "https://scratch.mit.edu/", "[]");
        String id = JsonPath.read(start(f, f.mayaId(), siteId, 10)
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        mockMvc.perform(post("/api/learn/sessions/{id}/end", id).header("Authorization", auth(f))
                        .param("memberId", f.momId()))
                .andExpect(status().isForbidden());
        endOwn(f, id, f.mayaId());
        mockMvc.perform(get("/api/learn/sessions/active").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    // ------------------------------------------------------------ helpers

    private record Family(String token, String momId, String mayaId) {}

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Learn Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ln_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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

    private static String site(String title, String url, String memberIds) {
        return """
                {"title": "%s", "url": "%s", "category": "Coding", "icon": "🐱", "memberIds": %s}"""
                .formatted(title, url, memberIds);
    }

    private String addSite(Family f, String title, String url, String memberIds) throws Exception {
        String body = mockMvc.perform(post("/api/learn/sites").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(site(title, url, memberIds)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private ResultActions start(Family f, String memberId, String siteId, int minutes) throws Exception {
        return mockMvc.perform(post("/api/learn/sessions").header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\": \"%s\", \"siteId\": \"%s\", \"minutes\": %d}"
                        .formatted(memberId, siteId, minutes)));
    }

    private void endOwn(Family f, String id, String memberId) throws Exception {
        mockMvc.perform(post("/api/learn/sessions/{id}/end", id).header("Authorization", auth(f))
                        .param("memberId", memberId))
                .andExpect(status().isNoContent());
    }

    private void saveSettings(Family f, String fields) throws Exception {
        mockMvc.perform(put("/api/learn/settings").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" + fields + "}"))
                .andExpect(status().isOk());
    }

    private void give(Family f, String memberId, int points) throws Exception {
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"approverMemberId": "%s", "pin": "%s", "memberId": "%s", "points": %d}"""
                                .formatted(f.momId(), MOM_PIN, memberId, points)))
                .andExpect(status().isOk());
    }

    private String parentPass(Family f) throws Exception {
        String body = mockMvc.perform(post("/api/family/unlock").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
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
