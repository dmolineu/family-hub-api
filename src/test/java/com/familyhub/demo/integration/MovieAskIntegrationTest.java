package com.familyhub.demo.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Movie Night's "ask for a movie" through Seerr (homelab OPEN-ITEMS, 12-14 batch item 1;
 * user 2026-12-14: "no approval for parents"). A parent's ask, sent with their 5-minute
 * unlock, goes to Seerr at once; anyone else's waits until a parent approves it with the
 * PIN, or declines it. A family with no parent PIN has nobody to wait for.
 */
@SpringBootTest(properties = {MovieNightFakes.PLEX_URL, MovieNightFakes.PLEX_TOKEN,
        MovieNightFakes.SEERR_URL, MovieNightFakes.SEERR_KEY})
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovieNightFakes.class})
@ActiveProfiles("test")
class MovieAskIntegrationTest {
    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";
    private static final List<Integer> SENT = MovieNightFakes.SENT;
    private static final AtomicBoolean SEERR_DOWN = MovieNightFakes.SEERR_DOWN;

    @Autowired
    private MockMvc mockMvc;

    private record Family(String jwt, String momId, String mayaId) {}

    @BeforeEach
    void reset() {
        SENT.clear();
        SEERR_DOWN.set(false);
    }

    @Test
    void configSaysAskingIsOn() throws Exception {
        mockMvc.perform(get("/api/movie-night/config").header("Authorization", "Bearer " + register(true).jwt()))
                .andExpect(jsonPath("$.data.asksEnabled").value(true));
    }

    @Test
    void searchShowsMoviesWithWhetherTheFamilyHasThem() throws Exception {
        mockMvc.perform(get("/api/movie-night/asks/search").param("query", "elf")
                        .header("Authorization", "Bearer " + register(true).jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].title", contains("Elf", "Elf Again")))
                .andExpect(jsonPath("$.data[0].status").value("available"))
                .andExpect(jsonPath("$.data[0].posterPath").value("/elf.jpg"))
                .andExpect(jsonPath("$.data[1].tmdbId").value(20));
    }

    @Test
    void aFoundMoviesPosterComesThroughThisServer() throws Exception {
        String jwt = register(true).jwt();
        mockMvc.perform(poster(jwt, "/elf.jpg"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andExpect(content().bytes(new byte[]{7, 7}));
        mockMvc.perform(poster(jwt, "/none.jpg")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/movie-night/asks/poster").param("path", "/elf.jpg"))
                .andExpect(status().is4xxClientError());
        SEERR_DOWN.set(true);
        // Never reaches Seerr: only a plain image name is a poster.
        for (String path : List.of("/../../api/v1/user", "//evil.test/x.jpg", "/a/b.jpg", "/elf.jpg?x=1",
                "elf.jpg", "/elf.svg", "/%2e%2e.jpg", "")) {
            mockMvc.perform(poster(jwt, path)).andExpect(status().isNotFound());
        }
        mockMvc.perform(poster(jwt, "/elf.jpg")).andExpect(status().isServiceUnavailable());
    }

    private static MockHttpServletRequestBuilder poster(String jwt, String path) {
        return get("/api/movie-night/asks/poster").param("path", path).header("Authorization", "Bearer " + jwt);
    }

    @Test
    void anEmptySearchIsRefused() throws Exception {
        mockMvc.perform(get("/api/movie-night/asks/search").param("query", "  ")
                        .header("Authorization", "Bearer " + register(true).jwt()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aKidsAskWaitsForAParent() throws Exception {
        Family f = register(true);
        mockMvc.perform(ask(f, 20, "Elf Again", f.mayaId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("WAITING"))
                .andExpect(jsonPath("$.data.askedByMemberId").value(f.mayaId()));
        assertThat(SENT).isEmpty();
        mockMvc.perform(get("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].title").value("Elf Again"))
                .andExpect(jsonPath("$.data[0].status").value("WAITING"));
    }

    @Test
    void aParentsAskGoesStraightToSeerr() throws Exception {
        Family f = register(true);
        mockMvc.perform(ask(f, 20, "Elf Again", f.momId()).header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SENT"))
                .andExpect(jsonPath("$.data.decidedAt").isNotEmpty());
        assertThat(SENT).containsExactly(20);
    }

    @Test
    void aMadeUpPassStillWaits() throws Exception {
        Family f = register(true);
        mockMvc.perform(ask(f, 20, "Elf Again", f.mayaId()).header("X-Parent-Pass", "pp_made-up"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("WAITING"));
        assertThat(SENT).isEmpty();
    }

    @Test
    void withNoParentPinNobodyWaits() throws Exception {
        Family f = register(false);
        mockMvc.perform(ask(f, 20, "Elf Again", f.mayaId()))
                .andExpect(jsonPath("$.data.status").value("SENT"));
        assertThat(SENT).containsExactly(20);
    }

    @Test
    void approvingNeedsAParentAndSendsIt() throws Exception {
        Family f = register(true);
        String id = askId(f, 20);
        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", id).header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isForbidden());
        assertThat(SENT).isEmpty();
        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", id).header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SENT"));
        assertThat(SENT).containsExactly(20);
    }

    @Test
    void decliningNeedsAParentAndSendsNothing() throws Exception {
        Family f = register(true);
        String id = askId(f, 20);
        mockMvc.perform(post("/api/movie-night/asks/{id}/decline", id).header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/movie-night/asks/{id}/decline", id).header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DECLINED"));
        assertThat(SENT).isEmpty();
        // A decided ask cannot be approved afterwards.
        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", id).header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isConflict());
    }

    @Test
    void askingTwiceForTheSameMovieKeepsOneWaitingAsk() throws Exception {
        Family f = register(true);
        String first = askId(f, 20);
        String second = askId(f, 20);
        assertThat(second).isEqualTo(first);
        mockMvc.perform(get("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void aWaitingAskCountsForTheParentsUntilItIsDecided() throws Exception {
        Family f = register(true);
        Family other = register(true);
        askId(f, 20);
        String second = askId(f, 30);
        expectWaitingForParents(f, 2);
        expectWaitingForParents(other, 0);
        mockMvc.perform(get("/api/alerts").param("memberId", f.momId()).header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.parentAttentionCount").value(2))
                .andExpect(jsonPath("$.data.alerts[?(@.kind == 'PENDING_APPROVALS')].detail", contains("2 movies")))
                .andExpect(jsonPath("$.data.alerts[?(@.kind == 'PENDING_APPROVALS')].action",
                        contains("OPEN_APPROVALS")));

        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", second).header("Authorization", "Bearer " + f.jwt())
                .header("X-Parent-Pass", parentPass(f))).andExpect(status().isOk());
        expectWaitingForParents(f, 1);
        mockMvc.perform(get("/api/alerts").param("memberId", f.momId()).header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.alerts[?(@.kind == 'PENDING_APPROVALS')].detail", contains("1 movie")));
    }

    private void expectWaitingForParents(Family f, int movieAsks) throws Exception {
        mockMvc.perform(get("/api/chores/approvals/count").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.movieAsks").value(movieAsks));
    }

    @Test
    void whenSeerrIsDownTheAskStaysWaiting() throws Exception {
        Family f = register(true);
        String id = askId(f, 20);
        SEERR_DOWN.set(true);
        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", id).header("Authorization", "Bearer " + f.jwt())
                        .header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data[0].status").value("WAITING"));
        // A parent's own ask is not kept as sent when Seerr did not take it.
        mockMvc.perform(ask(f, 30, "Elf Three", f.momId()).header("X-Parent-Pass", parentPass(f)))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void anotherFamilyCannotSeeOrDecideAnAsk() throws Exception {
        Family mine = register(true);
        Family theirs = register(true);
        String id = askId(mine, 20);
        mockMvc.perform(get("/api/movie-night/asks").header("Authorization", "Bearer " + theirs.jwt()))
                .andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(post("/api/movie-night/asks/{id}/approve", id).header("Authorization", "Bearer " + theirs.jwt())
                        .header("X-Parent-Pass", parentPass(theirs)))
                .andExpect(status().isNotFound());
        assertThat(SENT).isEmpty();
    }

    @Test
    void aBadAskIsRefused() throws Exception {
        Family f = register(true);
        mockMvc.perform(post("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tmdbId\": 20, \"title\": \" \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tmdbId\": 0, \"title\": \"Elf\"}"))
                .andExpect(status().isBadRequest());
        Family other = register(true);
        mockMvc.perform(ask(f, 20, "Elf Again", other.mayaId()))
                .andExpect(status().isBadRequest());
    }

    private MockHttpServletRequestBuilder ask(Family f, int tmdbId, String title, String memberId) {
        return post("/api/movie-night/asks").header("Authorization", "Bearer " + f.jwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tmdbId\": %d, \"title\": \"%s\", \"year\": 2004, \"askedByMemberId\": \"%s\"}"
                        .formatted(tmdbId, title, memberId));
    }

    private String askId(Family f, int tmdbId) throws Exception {
        String body = mockMvc.perform(ask(f, tmdbId, "Movie " + tmdbId, f.mayaId()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private Family register(boolean withPin) throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Ask Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ma_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String jwt = JsonPath.read(body, "$.data.token");
        String momId = JsonPath.read(body, "$.data.family.members[0].id");
        String mayaId = JsonPath.read(body, "$.data.family.members[1].id");
        if (withPin) {
            mockMvc.perform(put("/api/family/members/{id}/pin", momId).header("Authorization", "Bearer " + jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                    .andExpect(status().isNoContent());
        }
        return new Family(jwt, momId, mayaId);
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
