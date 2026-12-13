package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.service.FamilyEventBus;
import com.familyhub.demo.service.NtfySender;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class AlertsAndPushIntegrationTest {
    private static final String PASSWORD = "test-password-123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FamilyEventBus eventBus;

    @MockitoBean
    private NtfySender ntfySender;

    private record FamilyCtx(String token, String momId, String mayaId) {}

    private FamilyCtx registerFamily() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Alert Family",
                                 "members": [{"name": "Mom", "color": "coral"},
                                             {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("al_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data.family.members[*].id");
        FamilyCtx ctx = new FamilyCtx(JsonPath.read(body, "$.data.token"), ids.get(0), ids.get(1));

        // Make Maya a KID
        mockMvc.perform(put("/api/family/members/{id}/role", ctx.mayaId())
                        .header("Authorization", "Bearer " + ctx.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"KID\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        return ctx;
    }

    @Test
    void alertsAggregateParentApprovalsKidChoresAndProgressRings() throws Exception {
        FamilyCtx f = registerFamily();
        String auth = "Bearer " + f.token();

        // Create a daily chore for Maya
        mockMvc.perform(post("/api/chores/templates")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Make bed", "assignedToMemberIds": ["%s"], "cadence": "DAILY",
                                 "activeFrom": "2026-01-01", "points": 5}
                                """.formatted(f.mayaId())))
                .andExpect(status().isCreated());

        // Maya submits a point request -> creates a pending approval for parents
        mockMvc.perform(post("/api/chores/point-requests")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId": "%s", "points": 3, "reason": "Helped unload groceries"}
                                """.formatted(f.mayaId())))
                .andExpect(status().isCreated());

        // Parent (Mom) view sees PENDING_APPROVALS and memberProgress for Maya (1 remaining)
        mockMvc.perform(get("/api/alerts")
                        .param("memberId", f.momId())
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentAttentionCount").value(1))
                .andExpect(jsonPath("$.data.alerts[*].kind", hasItem("PENDING_APPROVALS")))
                .andExpect(jsonPath("$.data.alerts[?(@.kind == 'PENDING_APPROVALS')].action", hasItem("OPEN_APPROVALS")))
                .andExpect(jsonPath("$.data.memberProgress", hasSize(2)))
                .andExpect(jsonPath("$.data.memberProgress[?(@.name == 'Maya')].choresRemaining", hasItem(1)));

        // Kid (Maya) view sees REMAINING_CHORES, NOT PENDING_APPROVALS
        String kidRes = mockMvc.perform(get("/api/alerts")
                        .param("memberId", f.mayaId())
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alerts[*].kind", hasItem("REMAINING_CHORES")))
                .andExpect(jsonPath("$.data.alerts[?(@.kind == 'REMAINING_CHORES')].action", hasItem("NAVIGATE_CHORES")))
                .andReturn().getResponse().getContentAsString();
        assertThat(kidRes).doesNotContain("PENDING_APPROVALS");
    }

    @Test
    void pushSubscriptionsAndNotificationPreferencesRoundTrip() throws Exception {
        FamilyCtx f = registerFamily();
        String auth = "Bearer " + f.token();

        // Update Mom's notification channels (including per-member ntfy topic)
        mockMvc.perform(put("/api/family/members/{id}/notifications", f.momId())
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "mom@example.com", "emailAlertsEnabled": true, "pushAlertsEnabled": true,
                                 "ntfyTopicUrl": "https://ntfy.sh/test-familyhub-topic", "ntfyAlertsEnabled": true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("mom@example.com"))
                .andExpect(jsonPath("$.data.emailAlertsEnabled").value(true))
                .andExpect(jsonPath("$.data.pushAlertsEnabled").value(true))
                .andExpect(jsonPath("$.data.ntfyTopicUrl").value("https://ntfy.sh/test-familyhub-topic"))
                .andExpect(jsonPath("$.data.ntfyAlertsEnabled").value(true));

        // Rejects non-HTTPS ntfy topic URLs
        mockMvc.perform(put("/api/family/members/{id}/notifications", f.momId())
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ntfyTopicUrl": "http://ntfy.sh/insecure"}
                                """))
                .andExpect(status().isBadRequest());

        // Register a Web Push subscription for Mom
        String endpoint = "https://push.example.com/sub/" + UUID.randomUUID();
        mockMvc.perform(post("/api/push/subscriptions")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"endpoint": "%s", "p256dh": "test-p256dh-placeholder",
                                 "auth": "test-auth-placeholder", "memberId": "%s", "deviceLabel": "Mom Phone"}
                                """.formatted(endpoint, f.momId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberId").value(f.momId()))
                .andExpect(jsonPath("$.data.deviceLabel").value("Mom Phone"));

        // Config reflects 1 active subscription
        mockMvc.perform(get("/api/push/config").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.subscriptionCount").value(1));

        // Test alert endpoint dispatches to Mom's configured ntfy topic
        when(ntfySender.send(anyString(), anyString(), anyString(), any(), anyString(), any()))
                .thenReturn(true);
        mockMvc.perform(post("/api/push/test")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\": \"" + f.momId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pushSent").value(0))
                .andExpect(jsonPath("$.data.ntfySent").value(1));

        // Unsubscribe removes it
        mockMvc.perform(delete("/api/push/subscriptions")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endpoint\": \"" + endpoint + "\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/push/config").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.subscriptionCount").value(0));
    }

    @Test
    void sseStreamEndpointAcceptsAuthenticatedClient() throws Exception {
        FamilyCtx f = registerFamily();
        mockMvc.perform(get("/api/stream")
                        .header("Authorization", "Bearer " + f.token()))
                .andExpect(request().asyncStarted());
        assertThat(eventBus).isNotNull();
    }
}
