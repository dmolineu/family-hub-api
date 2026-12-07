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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kids submit point requests, parents selectively approve or decline with their PIN, and every step is logged. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class PointRequestIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void kidSubmitsAndParentSelectivelyApprovesAndDeclinesWithFullLog() throws Exception {
        Family f = familyWithAKid();

        // Kid submits two requests — neither awards points until a parent approves.
        String req1 = submit(f, f.mayaId(), 5, "Unloaded the dishwasher");
        String req2 = submit(f, f.mayaId(), 3, "Walked the dog");

        assertThat(points(f, f.mayaId())).isEqualTo(0);

        mockMvc.perform(get("/api/chores/approvals/count").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pointRequests").value(2));

        mockMvc.perform(get("/api/chores/point-requests").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].reason").value("Unloaded the dishwasher"))
                .andExpect(jsonPath("$.data[0].points").value(5));

        // Wrong PIN and kid PIN are refused.
        mockMvc.perform(post("/api/chores/point-requests/decide").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decide(f.momId(), "0000", List.of(req1), List.of(), null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/chores/point-requests/decide").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decide(f.mayaId(), MOM_PIN, List.of(req1), List.of(), null)))
                .andExpect(status().isForbidden());
        assertThat(points(f, f.mayaId())).isEqualTo(0);

        // Parent approves req1 (+5) and declines req2 (0, with reason).
        mockMvc.perform(post("/api/chores/point-requests/decide").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decide(f.momId(), MOM_PIN, List.of(req1), List.of(req2), "Already on chore board")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approved").value(1))
                .andExpect(jsonPath("$.data.declined").value(1));

        assertThat(points(f, f.mayaId())).isEqualTo(5);

        mockMvc.perform(get("/api/chores/point-requests").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(get("/api/chores/approvals/count").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pointRequests").value(0));

        // Audit log contains both requests, the approval (+5), and the decline (0 with reason).
        String logBody = mockMvc.perform(post("/api/chores/activity").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + f.momId() + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> kinds = JsonPath.read(logBody, "$.data[*].kind");
        assertThat(kinds).containsExactlyInAnyOrder(
                "POINTS_REQUESTED", "POINTS_REQUESTED", "POINTS_APPROVED", "POINTS_DECLINED"
        );
    }

    @Test
    void kidCanCancelOwnPendingRequestButNobodyElseCan() throws Exception {
        Family f = familyWithAKid();
        String req = submit(f, f.mayaId(), 2, "Cleaned up toys");

        mockMvc.perform(post("/api/chores/point-requests/{id}/cancel", req).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"" + f.momId() + "\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/chores/point-requests/{id}/cancel", req).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"" + f.mayaId() + "\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/chores/point-requests").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    private String submit(Family f, String memberId, int points, String reason) throws Exception {
        String body = mockMvc.perform(post("/api/chores/point-requests").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "points": %d, "reason": "%s"}"""
                                .formatted(memberId, points, reason)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.points").value(points))
                .andExpect(jsonPath("$.data.reason").value(reason))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private static String decide(String approverId, String pin, List<String> approve, List<String> decline,
                                 String reason) {
        return """
                {"approverMemberId": "%s", "pin": "%s", "approve": %s, "decline": %s, "reason": %s}"""
                .formatted(approverId, pin, json(approve), json(decline), reason == null ? "null" : "\"" + reason + "\"");
    }

    private static String json(List<String> ids) {
        return ids.stream().map(id -> "\"" + id + "\"").toList().toString();
    }

    private record Family(String token, String momId, String mayaId) {}

    private Family familyWithAKid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Points Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("pr_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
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
