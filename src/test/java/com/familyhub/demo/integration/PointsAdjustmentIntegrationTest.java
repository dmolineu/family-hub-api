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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A parent gives or takes away points by hand, with their own PIN: a starting balance
 * carried over from another app, a bonus, or a penalty. Each one is a line in the
 * points log, so a balance stays the sum of a member's lines.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class PointsAdjustmentIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aParentGivesPointsAndTheyShowInTheBalanceAndTheLog() throws Exception {
        Family f = familyWithAKid();

        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), 39, "Carried over from Skylight")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value(f.mayaId()))
                .andExpect(jsonPath("$.data.points").value(39));

        assertThat(points(f, f.mayaId())).isEqualTo(39);

        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].kind").value("ADJUSTED"))
                .andExpect(jsonPath("$.data[0].choreTitle").value("Points added"))
                .andExpect(jsonPath("$.data[0].points").value(39))
                .andExpect(jsonPath("$.data[0].memberName").value("Maya"))
                .andExpect(jsonPath("$.data[0].actorName").value("Mom"))
                .andExpect(jsonPath("$.data[0].reason").value("Carried over from Skylight"));
    }

    @Test
    void aParentTakesPointsAwayButNotBelowZero() throws Exception {
        Family f = familyWithAKid();
        adjustOk(f, f.mayaId(), 10);

        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), -11, null)))
                .andExpect(status().isConflict());
        assertThat(points(f, f.mayaId())).isEqualTo(10);

        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), -4, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.points").value(6));

        mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(jsonPath("$.data[0].choreTitle").value("Points taken away"))
                .andExpect(jsonPath("$.data[0].points").value(-4));
    }

    @Test
    void pointsAwaitingARewardDecisionCannotBeTakenAway() throws Exception {
        Family f = familyWithAKid();
        adjustOk(f, f.mayaId(), 10);
        String rewardId = JsonPath.read(mockMvc.perform(post("/api/rewards").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"approverMemberId": "%s", "pin": "%s", "title": "Ice cream", "points": 8}"""
                                .formatted(f.momId(), MOM_PIN)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mockMvc.perform(post("/api/rewards/{id}/redemptions", rewardId).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"" + f.mayaId() + "\"}"))
                .andExpect(status().isCreated());

        // 8 of the 10 are held for the ice cream, so only 2 can go.
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), -3, null)))
                .andExpect(status().isConflict());
    }

    @Test
    void onlyAParentWithTheRightPinCanAdjust() throws Exception {
        Family f = familyWithAKid();

        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), "0000", f.mayaId(), 5, null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.mayaId(), MOM_PIN, f.mayaId(), 5, null)))
                .andExpect(status().isForbidden());
        assertThat(points(f, f.mayaId())).isZero();
    }

    @Test
    void zeroOrHugeAmountsAndStrangersAreRefused() throws Exception {
        Family f = familyWithAKid();
        Family other = familyWithAKid();

        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), 0, null)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, f.mayaId(), 10_001, null)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, other.mayaId(), 5, null)))
                .andExpect(status().isNotFound());
    }

    // ----------------------------------------------------------------- helpers

    private record Family(String token, String momId, String mayaId) {}

    /** Mom (a parent with a PIN) and Maya (a kid). */
    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Points Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("pa_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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

    private void adjustOk(Family f, String memberId, int points) throws Exception {
        mockMvc.perform(post("/api/chores/points/adjust").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjust(f.momId(), MOM_PIN, memberId, points, null)))
                .andExpect(status().isOk());
    }

    private static String adjust(String approverId, String pin, String memberId, int points, String reason) {
        return """
                {"approverMemberId": "%s", "pin": "%s", "memberId": "%s", "points": %d, "reason": %s}"""
                .formatted(approverId, pin, memberId, points, reason == null ? "null" : "\"" + reason + "\"");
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
