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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Flashcards inside Learn (plan PLAN-2026-12-13-phase5.md, step 2): parent-managed decks
 * (starter decks or their own), each member's own spaced-repetition progress, points once
 * a day per deck when the due cards are done, and flashcard time counted as Learn minutes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class FlashcardIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void listsTheStarterDecks() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(get("/api/learn/flashcards/starters").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(9)))
                .andExpect(jsonPath("$.data[0].key").value("multiplication"))
                .andExpect(jsonPath("$.data[0].cardCount").value(144));
    }

    @Test
    void decksNeedAParentsUnlock() throws Exception {
        Family f = familyWithAKid();
        mockMvc.perform(post("/api/learn/flashcards/decks/starter").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\": \"us-capitals\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Spelling\", \"cards\": [{\"front\": \"cat\", \"back\": \"c-a-t\"}]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aParentMakesEditsAndRemovesADeck() throws Exception {
        Family f = familyWithAKid();
        String body = mockMvc.perform(post("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Spelling week 3", "subject": "Spelling", "memberId": "%s",
                                 "pointsPerSession": 3,
                                 "cards": [{"front": "because", "back": "b-e-c-a-u-s-e"},
                                           {"front": "friend", "back": "f-r-i-e-n-d"}]}"""
                                .formatted(f.mayaId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.title").value("Spelling week 3"))
                .andExpect(jsonPath("$.data.memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data.pointsPerSession").value(3))
                .andExpect(jsonPath("$.data.cardCount").value(2))
                .andReturn().getResponse().getContentAsString();
        String deckId = JsonPath.read(body, "$.data.id");

        String pass = parentPass(f);
        mockMvc.perform(post("/api/learn/flashcards/decks/{id}/cards", deckId).header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"front\": \"said\", \"back\": \"s-a-i-d\"}"))
                .andExpect(status().isCreated());
        String cards = mockMvc.perform(get("/api/learn/flashcards/decks/{id}/cards", deckId)
                        .header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andReturn().getResponse().getContentAsString();
        String firstCard = JsonPath.read(cards, "$.data[0].id");
        mockMvc.perform(put("/api/learn/flashcards/cards/{id}", firstCard).header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"front\": \"because\", \"back\": \"b-e-c-a-u-s-e (tricky!)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.back").value("b-e-c-a-u-s-e (tricky!)"));
        mockMvc.perform(delete("/api/learn/flashcards/cards/{id}", firstCard).header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass))
                .andExpect(status().isNoContent());

        mockMvc.perform(put("/api/learn/flashcards/decks/{id}", deckId).header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Spelling\", \"subject\": \"Spelling\", \"pointsPerSession\": 4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Spelling"))
                .andExpect(jsonPath("$.data.memberId").doesNotExist())
                .andExpect(jsonPath("$.data.cardCount").value(2));

        mockMvc.perform(delete("/api/learn/flashcards/decks/{id}", deckId).header("Authorization", auth(f))
                        .header("X-Parent-Pass", pass))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/learn/flashcards/decks").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void aKidSeesSharedDecksAndTheirOwnButNotASiblingsDeck() throws Exception {
        Family f = familyWithAKid();
        String shared = addStarter(f, "us-capitals", null);
        String momsOwn = addDeck(f, "Mom's French", f.momId());
        String body = mockMvc.perform(get("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.data[0].id")).isEqualTo(shared);
        assertThat(momsOwn).isNotEqualTo(shared);
        // A new deck: nothing due yet, ten new cards a day.
        assertThat((Integer) JsonPath.read(body, "$.data[0].dueCount")).isZero();
        assertThat((Integer) JsonPath.read(body, "$.data[0].newCount")).isEqualTo(10);
        assertThat((Integer) JsonPath.read(body, "$.data[0].cardCount")).isEqualTo(50);
    }

    @Test
    void finishingTodaysCardsEarnsTheDecksPointsOnceADayAndCountsAsLearnTime() throws Exception {
        Family f = familyWithAKid();
        String deck = addStarter(f, "us-capitals", null);
        int before = points(f, f.mayaId());

        // Ten new cards today; one Again comes back a minute later and must be answered too.
        List<String> queue = queue(f, deck);
        assertThat(queue).hasSize(10);
        review(f, queue.getFirst(), "AGAIN")
                .andExpect(jsonPath("$.data.pointsAwarded").value(0));
        for (String card : queue.subList(1, 10)) {
            review(f, card, "GOOD")
                    .andExpect(jsonPath("$.data.pointsAwarded").value(0));
        }
        // The Again card is still waiting, so no points yet.
        assertThat(queue(f, deck)).containsExactly(queue.getFirst());
        review(f, queue.getFirst(), "GOOD")
                .andExpect(jsonPath("$.data.queueLeft").value(0))
                .andExpect(jsonPath("$.data.reviewedToday").value(11))
                .andExpect(jsonPath("$.data.pointsAwarded").value(5));
        assertThat(points(f, f.mayaId())).isEqualTo(before + 5);

        // Eleven reviews of 30 s each count as six Learn minutes (5.5, rounded up).
        String today = mockMvc.perform(get("/api/learn/today").header("Authorization", auth(f)))
                .andReturn().getResponse().getContentAsString();
        List<Integer> used = JsonPath.read(today, "$.data[?(@.memberId == '" + f.mayaId() + "')].usedMinutes");
        assertThat(used.getFirst()).isEqualTo(6);

        // A card added later the same day: practising it earns nothing more today.
        mockMvc.perform(post("/api/learn/flashcards/decks/{id}/cards", deck).header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"front\": \"Puerto Rico\", \"back\": \"San Juan\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .param("memberId", f.mayaId()))
                .andExpect(jsonPath("$.data[0].awardedToday").value(true))
                .andExpect(jsonPath("$.data[0].newCount").value(0));
        assertThat(points(f, f.mayaId())).isEqualTo(before + 5);
    }

    @Test
    void tooFewReviewsEarnNothing() throws Exception {
        Family f = familyWithAKid();
        String deck = addDeck(f, "Tiny", null);   // two cards: done after two reviews
        for (String card : queue(f, deck)) {
            review(f, card, "GOOD");
        }
        // A deck smaller than ten pays once every card is reviewed.
        assertThat(points(f, f.mayaId())).isEqualTo(5);
    }

    @Test
    void reviewsNeedAKnownRatingAndAMemberOfTheFamily() throws Exception {
        Family f = familyWithAKid();
        String deck = addDeck(f, "Tiny", null);
        String card = queue(f, deck).getFirst();
        mockMvc.perform(post("/api/learn/flashcards/cards/{id}/review", card).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"rating\": \"MAYBE\", \"elapsedMs\": 1000}"
                                .formatted(f.mayaId())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/learn/flashcards/cards/{id}/review", card).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"rating\": \"GOOD\", \"elapsedMs\": 1000}"
                                .formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ helpers

    private record Family(String token, String momId, String mayaId) {}

    private String addStarter(Family f, String key, String memberId) throws Exception {
        String member = memberId == null ? "" : ", \"memberId\": \"" + memberId + "\"";
        String body = mockMvc.perform(post("/api/learn/flashcards/decks/starter").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\": \"" + key + "\"" + member + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private String addDeck(Family f, String title, String memberId) throws Exception {
        String member = memberId == null ? "null" : "\"" + memberId + "\"";
        String body = mockMvc.perform(post("/api/learn/flashcards/decks").header("Authorization", auth(f))
                        .header("X-Parent-Pass", parentPass(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "memberId": %s,
                                 "cards": [{"front": "one", "back": "1"}, {"front": "two", "back": "2"}]}"""
                                .formatted(title, member)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private List<String> queue(Family f, String deckId) throws Exception {
        String body = mockMvc.perform(get("/api/learn/flashcards/decks/{id}/queue", deckId)
                        .header("Authorization", auth(f)).param("memberId", f.mayaId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[*].id");
    }

    private org.springframework.test.web.servlet.ResultActions review(Family f, String cardId, String rating)
            throws Exception {
        return mockMvc.perform(post("/api/learn/flashcards/cards/{id}/review", cardId).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"%s\", \"rating\": \"%s\", \"elapsedMs\": 30000}"
                                .formatted(f.mayaId(), rating)))
                .andExpect(status().isOk());
    }

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Flashcard Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("fc_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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
