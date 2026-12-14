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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class DeviceTokensAndObservatoryIntegrationTest {
    private static final String PASSWORD = "test-password-123";

    @Autowired
    private MockMvc mockMvc;

    private String registerToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Device Family",
                                 "members": [{"name": "Mom", "color": "coral"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("dev_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void tvStyleWallPairingAuthenticatesAndCanBeRevoked() throws Exception {
        String parentJwt = registerToken();

        // 1. Unauthenticated wall starts pairing
        String startBody = mockMvc.perform(post("/api/auth/pair/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\": \"Kitchen Pi\", \"deviceType\": \"KIOSK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String pairingId = JsonPath.read(startBody, "$.data.pairingId");
        String code = JsonPath.read(startBody, "$.data.code");

        // 2. Poll before approval -> PENDING
        mockMvc.perform(post("/api/auth/pair/poll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingId\": \"" + pairingId + "\", \"code\": \"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        // 3. Parent approves from phone
        String approveBody = mockMvc.perform(post("/api/devices/pair/approve")
                        .header("Authorization", "Bearer " + parentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"" + code + "\", \"name\": \"Kitchen Wall\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Kitchen Wall"))
                .andReturn().getResponse().getContentAsString();
        String deviceId = JsonPath.read(approveBody, "$.data.id");

        // 4. Wall polls -> APPROVED with one-time fh_dev_ token
        String pollBody = mockMvc.perform(post("/api/auth/pair/poll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingId\": \"" + pairingId + "\", \"code\": \"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andReturn().getResponse().getContentAsString();
        String deviceToken = JsonPath.read(pollBody, "$.data.token");
        assertThat(deviceToken).startsWith("fh_dev_");

        // 5. Second poll cannot re-read token -> CLAIMED
        mockMvc.perform(post("/api/auth/pair/poll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingId\": \"" + pairingId + "\", \"code\": \"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLAIMED"));

        // 6. Wall authenticates API calls with opaque device token
        mockMvc.perform(get("/api/family")
                        .header("Authorization", "Bearer " + deviceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Device Family"));

        // 7. Device appears in /api/devices
        mockMvc.perform(get("/api/devices")
                        .header("Authorization", "Bearer " + parentJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        // 8. Parent revokes device -> opaque token immediately returns 401
        mockMvc.perform(delete("/api/devices/{id}", deviceId)
                        .header("Authorization", "Bearer " + parentJwt))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/family")
                        .header("Authorization", "Bearer " + deviceToken))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Automation tokens (homelab scripts) reach only the extension API: a leaked pool-pump
     * script token must not read the family or delete photos (user, 2026-12-13).
     */
    @Test
    void automationTokenOnlyReachesTheExtensionApi() throws Exception {
        String parentJwt = registerToken();
        String issued = mockMvc.perform(post("/api/devices")
                        .header("Authorization", "Bearer " + parentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Pool script\", \"deviceType\": \"AUTOMATION\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String automationToken = JsonPath.read(issued, "$.data.token");

        mockMvc.perform(get("/api/family")
                        .header("Authorization", "Bearer " + automationToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/photos")
                        .header("Authorization", "Bearer " + automationToken))
                .andExpect(status().isUnauthorized());

        int extStatus = mockMvc.perform(get("/api/ext/ping")
                        .header("Authorization", "Bearer " + automationToken))
                .andReturn().getResponse().getStatus();
        assertThat(extStatus).isNotEqualTo(401);
    }

    @Test
    void observatoryConfigDefaultsToDisabledWhenUnset() throws Exception {
        String jwt = registerToken();
        mockMvc.perform(get("/api/observatory/config")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.webUrl").value(""));
    }
}
