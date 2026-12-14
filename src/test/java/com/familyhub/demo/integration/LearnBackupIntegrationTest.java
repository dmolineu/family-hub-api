package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Learn and its flashcards in the JSON backup: settings, kids' own limits, sites (with
 * who sees them), and decks with their cards and each member's progress on each card.
 * Session and answer logs stay out, like game time.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class LearnBackupIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private record Family(String token, UUID familyId, UUID aliceId, UUID bobId) {}

    @Test
    void roundTrip_bringsBackLearnAndFlashcardsAsTheyWere() throws Exception {
        Family f = family("Learn Backup Family");

        // Learn settings, Alice's own limit, and two sites (one only Bob sees).
        jdbcTemplate.update("""
                INSERT INTO learn_settings (family_id, enabled, costs_points, points_per_block, block_minutes,
                                            daily_cap_enabled, daily_cap_minutes)
                VALUES (?, true, true, 2, 10, true, 45)""", f.familyId());
        jdbcTemplate.update("INSERT INTO learn_member_limit (member_id, family_id, daily_minutes) VALUES (?, ?, 20)",
                f.aliceId(), f.familyId());
        UUID mathSite = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO learn_site (id, family_id, title, url, category, icon, kind, sort_order, enabled, created_at)
                VALUES (?, ?, 'Math Game', 'https://math.example.com/play', 'Math', '🔢', 'LINK', 0, true, now())""",
                mathSite, f.familyId());
        jdbcTemplate.update("INSERT INTO learn_site_member (site_id, member_id) VALUES (?, ?)", mathSite, f.bobId());
        jdbcTemplate.update("""
                INSERT INTO learn_site (id, family_id, title, url, kind, sort_order, enabled, created_at)
                VALUES (?, ?, 'Typing', 'https://typing.example.com', 'LINK', 1, false, now())""",
                UUID.randomUUID(), f.familyId());

        // A shared deck Alice has practised once, and a deck of Bob's own.
        String spelling = createDeck(f, """
                {"title": "Spelling", "memberId": null, "pointsPerSession": 5,
                 "cards": [{"front": "because", "back": "b-e-c-a-u-s-e"}, {"front": "friend", "back": "f-r-i-e-n-d"}]}""");
        createDeck(f, """
                {"title": "Capitals", "memberId": "%s", "pointsPerSession": 0,
                 "cards": [{"front": "Ohio", "back": "Columbus"}]}""".formatted(f.bobId()));
        String firstCard = JsonPath.read(mockMvc.perform(get("/api/learn/flashcards/decks/{id}/cards", spelling)
                        .header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        mockMvc.perform(post("/api/learn/flashcards/cards/{id}/review", firstCard).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"rating\": \"GOOD\", \"elapsedMs\": 3000}".formatted(f.aliceId())))
                .andExpect(status().isOk());

        // ----- export -----
        String backup = mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learn.settings.costsPoints").value(true))
                .andExpect(jsonPath("$.learn.settings.pointsPerBlock").value(2))
                .andExpect(jsonPath("$.learn.settings.blockMinutes").value(10))
                .andExpect(jsonPath("$.learn.settings.dailyCapMinutes").value(45))
                .andExpect(jsonPath("$.learn.memberLimits.length()").value(1))
                .andExpect(jsonPath("$.learn.memberLimits[0].member").value(f.aliceId().toString()))
                .andExpect(jsonPath("$.learn.memberLimits[0].dailyMinutes").value(20))
                .andExpect(jsonPath("$.learn.sites.length()").value(2))
                .andExpect(jsonPath("$.learn.sites[0].title").value("Math Game"))
                .andExpect(jsonPath("$.learn.sites[0].url").value("https://math.example.com/play"))
                .andExpect(jsonPath("$.learn.sites[0].kind").value("LINK"))
                .andExpect(jsonPath("$.learn.sites[0].members[0]").value(f.bobId().toString()))
                .andExpect(jsonPath("$.learn.sites[1].enabled").value(false))
                .andExpect(jsonPath("$.learn.sites[1].members.length()").value(0))
                .andExpect(jsonPath("$.learn.decks.length()").value(2))
                .andExpect(jsonPath("$.learn.decks[0].title").value("Spelling"))
                .andExpect(jsonPath("$.learn.decks[0].member").doesNotExist())
                .andExpect(jsonPath("$.learn.decks[0].cards[0].front").value("because"))
                .andExpect(jsonPath("$.learn.decks[0].cards[1].front").value("friend"))
                .andExpect(jsonPath("$.learn.decks[0].cards[0].progress[0].member").value(f.aliceId().toString()))
                .andExpect(jsonPath("$.learn.decks[0].cards[0].progress[0].reps").value(1))
                .andExpect(jsonPath("$.learn.decks[0].cards[1].progress.length()").value(0))
                .andExpect(jsonPath("$.learn.decks[1].member").value(f.bobId().toString()))
                .andReturn().getResponse().getContentAsString();

        // ----- change things: lose the decks, sites, limit and settings; add a stray deck -----
        jdbcTemplate.update("DELETE FROM flashcard_deck WHERE family_id = ?", f.familyId());
        jdbcTemplate.update("DELETE FROM learn_site WHERE family_id = ?", f.familyId());
        jdbcTemplate.update("DELETE FROM learn_member_limit WHERE family_id = ?", f.familyId());
        jdbcTemplate.update("DELETE FROM learn_settings WHERE family_id = ?", f.familyId());
        createDeck(f, """
                {"title": "Stray", "memberId": null, "pointsPerSession": 1, "cards": [{"front": "a", "back": "b"}]}""");

        // ----- restore, then the second export holds the same Learn section -----
        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(backup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.learnSites").value(2))
                .andExpect(jsonPath("$.data.flashcardDecks").value(2))
                .andExpect(jsonPath("$.data.flashcardCards").value(3));
        String again = mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> before = JsonPath.read(backup, "$.learn");
        Map<String, Object> after = JsonPath.read(again, "$.learn");
        assertThat(after).isEqualTo(before);

        // Alice's progress came back: the card she answered isn't due again today.
        String restoredSpelling = JsonPath.read(mockMvc.perform(get("/api/learn/flashcards/decks")
                        .header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString(), "$.data[?(@.title == 'Spelling')].id")
                .toString().replaceAll("[\\[\\]\"]", "");
        List<String> aliceQueue = JsonPath.read(mockMvc.perform(get("/api/learn/flashcards/decks/{id}/queue", restoredSpelling)
                        .param("memberId", f.aliceId().toString())
                        .header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString(), "$.data[*].front");
        assertThat(aliceQueue).containsExactly("friend");
    }

    @Test
    void restore_ofAFileFromBeforeLearn_leavesLearnEmpty() throws Exception {
        Family f = family("Old File Learn Family");
        createDeck(f, """
                {"title": "Later", "memberId": null, "pointsPerSession": 1, "cards": [{"front": "a", "back": "b"}]}""");

        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(minimalFile("Old File Learn Family", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.learnSites").value(0))
                .andExpect(jsonPath("$.data.flashcardDecks").value(0))
                .andExpect(jsonPath("$.data.flashcardCards").value(0));

        mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learn.decks.length()").value(0))
                .andExpect(jsonPath("$.learn.sites.length()").value(0));
    }

    @Test
    void restore_rejectsADeckForAnUnknownMember_andChangesNothing() throws Exception {
        Family f = family("Strict Learn Family");
        createDeck(f, """
                {"title": "Keep me", "memberId": null, "pointsPerSession": 1, "cards": [{"front": "a", "back": "b"}]}""");

        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(minimalFile("Strict Learn Family", """
                                , "learn": {"memberLimits": [], "sites": [],
                                   "decks": [{"title": "Ghost deck", "member": "ghost", "pointsPerSession": 1,
                                              "cards": [{"front": "a", "back": "b", "progress": []}]}]}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Flashcard deck \"Ghost deck\" refers to an unknown member."));

        mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.learn.decks.length()").value(1))
                .andExpect(jsonPath("$.learn.decks[0].title").value("Keep me"));
    }

    @Test
    void restore_rejectsASiteThatIsNotAWebAddress() throws Exception {
        Family f = family("Unsafe Site Family");

        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(minimalFile("Unsafe Site Family", """
                                , "learn": {"memberLimits": [], "decks": [],
                                   "sites": [{"title": "Sneaky", "url": "javascript:alert(1)", "kind": "LINK",
                                              "enabled": true, "members": []}]}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Learn site \"Sneaky\" doesn't have a web address the app will open."));
    }

    // ------------------------------------------------------------ helpers

    private Family family(String name) throws Exception {
        String registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "TestPassword123!", "familyName": "%s",
                                 "members": [{"name": "Alice", "color": "coral"}], "timezone": "America/Los_Angeles"}
                                """.formatted("l" + System.nanoTime(), name)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(registration, "$.data.token");
        UUID familyId = UUID.fromString(JsonPath.read(registration, "$.data.family.id"));
        UUID aliceId = UUID.fromString(JsonPath.read(registration, "$.data.family.members[0].id"));
        String bob = mockMvc.perform(post("/api/family/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Bob\", \"color\": \"teal\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Family(token, familyId, aliceId, UUID.fromString(JsonPath.read(bob, "$.data.id")));
    }

    private String createDeck(Family f, String body) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    /** A file with Alice and Bob and nothing else; {@code extra} adds fields after "events". */
    private static String minimalFile(String familyName, String extra) {
        return """
                {"version": 1, "exportedAt": "2026-12-14T18:00:00Z",
                 "family": {"name": "%s"},
                 "members": [{"ref": "m1", "name": "Alice", "color": "coral"}, {"ref": "m2", "name": "Bob", "color": "teal"}],
                 "chores": [],
                 "lists": {"showCompletedByDefault": true, "categories": [], "lists": []},
                 "recipes": [], "meals": [], "events": []%s}
                """.formatted(familyName, extra);
    }

    private static String auth(Family f) {
        return "Bearer " + f.token();
    }
}
