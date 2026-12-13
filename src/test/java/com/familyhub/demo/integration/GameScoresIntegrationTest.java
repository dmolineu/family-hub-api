package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The family leaderboard: each member's best score per game, sent by the game while the
 * session that paid for it runs (and for two minutes after, for the score of the round
 * the end of the session cut short).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, GameScoresIntegrationTest.MovableClockConfig.class})
@ActiveProfiles("test")
class GameScoresIntegrationTest {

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
    void eachPlayerKeepsTheirBestAndTheBoardShowsTheFamily() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String maya = session(f, f.mayaId(), 10);

        score(f, maya, "fruit-chop", 120)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.game").value("fruit-chop"))
                .andExpect(jsonPath("$.data.score").value(120))
                .andExpect(jsonPath("$.data.best").value(120))
                .andExpect(jsonPath("$.data.newBest").value(true))
                .andExpect(jsonPath("$.data.familyRecord").value(true));
        score(f, maya, "fruit-chop", 80)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.best").value(120))
                .andExpect(jsonPath("$.data.newBest").value(false))
                .andExpect(jsonPath("$.data.familyRecord").value(false));
        score(f, maya, "fruit-chop", 150)
                .andExpect(jsonPath("$.data.best").value(150))
                .andExpect(jsonPath("$.data.newBest").value(true))
                .andExpect(jsonPath("$.data.familyRecord").value(true));
        score(f, maya, "mole-bop", 30).andExpect(status().isOk());

        // Mom's first score is her best, but Maya holds the family record.
        String mom = session(f, f.momId(), 30);
        score(f, mom, "fruit-chop", 100)
                .andExpect(jsonPath("$.data.newBest").value(true))
                .andExpect(jsonPath("$.data.familyRecord").value(false));

        mockMvc.perform(get("/api/games/scores").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].game").value("fruit-chop"))
                .andExpect(jsonPath("$.data[0].memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data[0].memberName").value("Maya"))
                .andExpect(jsonPath("$.data[0].score").value(150))
                .andExpect(jsonPath("$.data[0].achievedAt").exists())
                .andExpect(jsonPath("$.data[1].game").value("fruit-chop"))
                .andExpect(jsonPath("$.data[1].memberName").value("Mom"))
                .andExpect(jsonPath("$.data[1].score").value(100))
                .andExpect(jsonPath("$.data[2].game").value("mole-bop"))
                .andExpect(jsonPath("$.data[2].score").value(30));
    }

    @Test
    void aScoreCountsUntilTwoMinutesAfterTheSessionEnds() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String timed = session(f, f.mayaId(), 4);

        clock.advance(Duration.ofMinutes(5));
        score(f, timed, "bubble-pop", 40).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(61));
        score(f, timed, "bubble-pop", 50).andExpect(status().isConflict());

        // Stopped early: the two minutes run from the stop, not from the time bought.
        String stopped = session(f, f.mayaId(), 10);
        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(post("/api/games/sessions/{id}/end", stopped).header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(status().isNoContent());
        clock.advance(Duration.ofSeconds(119));
        score(f, stopped, "bubble-pop", 60).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(2));
        score(f, stopped, "bubble-pop", 70).andExpect(status().isConflict());
    }

    @Test
    void aSessionWithNoLimitTakesScoresUntilItIsStopped() throws Exception {
        Family f = familyWithAKid();
        String open = JsonPath.read(mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"unlimited\": true, \"pin\": \"%s\"}"
                                .formatted(f.momId(), MOM_PIN)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        clock.advance(Duration.ofHours(10));
        score(f, open, "fruit-chop", 30).andExpect(status().isOk());
        mockMvc.perform(post("/api/games/sessions/{id}/end", open).header("Authorization", auth(f))
                        .param("memberId", f.momId()))
                .andExpect(status().isNoContent());
        clock.advance(Duration.ofSeconds(119));
        score(f, open, "fruit-chop", 40).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(2));
        score(f, open, "fruit-chop", 50).andExpect(status().isConflict());
    }

    @Test
    void onlyScoredGamesAndSensibleScoresAreKept() throws Exception {
        Family f = familyWithAKid();
        give(f, f.mayaId(), 20);
        String s = session(f, f.mayaId(), 10);

        score(f, s, "four-in-a-row", 1).andExpect(status().isBadRequest());
        score(f, s, "anything", 1).andExpect(status().isBadRequest());
        score(f, s, "fruit-chop", -1).andExpect(status().isBadRequest());
        score(f, s, "fruit-chop", 1_000_001).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/games/sessions/{id}/scores", s).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\": 5}"))
                .andExpect(status().isBadRequest());
        for (String game : List.of("fruit-chop", "mole-bop", "brick-breaker", "bubble-pop", "slide-merge",
                "pupduku", "tag-team-dash", "treasure-drop")) {
            score(f, s, game, 1).andExpect(status().isOk());
        }
    }

    @Test
    void anotherFamilysSessionsAndScoresAreOffLimits() throws Exception {
        Family f = familyWithAKid();
        Family other = familyWithAKid();
        give(f, f.mayaId(), 20);
        String mine = session(f, f.mayaId(), 10);
        score(f, mine, "fruit-chop", 10).andExpect(status().isOk());

        score(other, mine, "fruit-chop", 999).andExpect(status().isNotFound());
        score(other, UUID.randomUUID().toString(), "fruit-chop", 1).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/games/scores").header("Authorization", auth(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    // ----------------------------------------------------------------- helpers

    private record Family(String token, String momId, String mayaId) {}

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Scores Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("gs_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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

    /** Starts a session; Mom's own game carries her PIN (parents need it, 2026-12-09). */
    private String session(Family f, String memberId, int minutes) throws Exception {
        String pin = memberId.equals(f.momId()) ? ", \"pin\": \"" + MOM_PIN + "\"" : "";
        String body = mockMvc.perform(post("/api/games/sessions").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"minutes\": %d%s}".formatted(memberId, minutes, pin)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private ResultActions score(Family f, String sessionId, String game, int score) throws Exception {
        return mockMvc.perform(post("/api/games/sessions/{id}/scores", sessionId).header("Authorization", auth(f))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"game\": \"%s\", \"score\": %d}".formatted(game, score)));
    }

    private String auth(Family f) {
        return "Bearer " + f.token();
    }

    /** A clock the test moves forward, so a session can run out without waiting. */
    static class MovableClock extends Clock {
        private Instant now = Instant.now();

        void reset() {
            now = Instant.now();
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class MovableClockConfig {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }
    }
}
