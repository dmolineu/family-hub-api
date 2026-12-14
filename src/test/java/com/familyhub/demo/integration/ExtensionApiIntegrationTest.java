package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.service.AlertDispatchService;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The extension API (plan PLAN-2026-12-13-phase5.md, step 3): home-lab scripts holding an
 * AUTOMATION device token push status tiles and notices; the wall reads them back for its
 * Home strip. Tiles and notices expire on their own so a dead script never leaves a stale
 * "pump running" on the wall, and a high notice pushes to parents only when it first appears.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ExtensionApiIntegrationTest.Config.class})
@ActiveProfiles("test")
class ExtensionApiIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private AlertDispatchService alertDispatchService;

    @Test
    void onlyAutomationTokensWrite() throws Exception {
        Family f = registerFamily();
        mockMvc.perform(put("/api/ext/sources/pool/widgets").header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(poolWidgets("Running")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/ext/sources/ups/notifications").header("Authorization", "Bearer " + f.jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onBattery()))
                .andExpect(status().isForbidden());
    }

    @Test
    void automationTokensCannotReadTheFeed() throws Exception {
        Family f = registerFamily();
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.automation()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aSourceReplacesItsOwnTilesOnly() throws Exception {
        Family f = registerFamily();
        pushWidgets(f, "pool", poolWidgets("Running"));
        pushWidgets(f, "ups", """
                {"widgets": [{"key": "power", "title": "Power", "value": "Mains", "detail": "Battery 100%",
                              "icon": "plug", "tone": "ok"}]}""");

        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.widgets", hasSize(3)))
                .andExpect(jsonPath("$.data.widgets[?(@.source == 'pool' && @.key == 'pump')].value").value("Running"))
                .andExpect(jsonPath("$.data.widgets[?(@.source == 'ups')].tone").value("ok"));

        pushWidgets(f, "pool", """
                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "Off", "icon": "pool", "tone": "ok"}]}""");

        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.widgets", hasSize(2)))
                .andExpect(jsonPath("$.data.widgets[?(@.source == 'pool')].value").value("Off"))
                .andExpect(jsonPath("$.data.widgets[?(@.source == 'ups')].value").value("Mains"));
    }

    @Test
    void tilesExpireWhenTheScriptStopsSending() throws Exception {
        Family f = registerFamily();
        pushWidgets(f, "pool", """
                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "Running", "icon": "pool",
                              "tone": "ok", "ttlSeconds": 120}]}""");
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.widgets", hasSize(1)));

        clock.advance(Duration.ofMinutes(3));

        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.widgets", hasSize(0)));
    }

    @Test
    void badTilesAreRefused() throws Exception {
        Family f = registerFamily();
        mockMvc.perform(put("/api/ext/sources/{source}/widgets", "Not A Slug!")
                        .header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(poolWidgets("Running")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/ext/sources/pool/widgets").header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "On", "icon": "pool",
                                              "tone": "purple"}]}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/ext/sources/pool/widgets").header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "On", "icon": "pool",
                                              "tone": "ok", "ttlSeconds": 999999}]}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aHighNoticePushesToParentsOnceAndClearsWhenDeleted() throws Exception {
        Family f = registerFamily();
        postNotice(f, "ups", onBattery());
        postNotice(f, "ups", onBattery());

        verify(alertDispatchService, times(1)).notifyParents(any(), eq("Power cut: on battery"),
                eq("The UPS is on battery at 87%."), anyString(), anyString());
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.notices", hasSize(1)))
                .andExpect(jsonPath("$.data.notices[0].severity").value("high"))
                .andExpect(jsonPath("$.data.notices[0].title").value("Power cut: on battery"));

        mockMvc.perform(delete("/api/ext/sources/ups/notifications/{key}", "on-battery")
                        .header("Authorization", "Bearer " + f.automation()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.notices", hasSize(0)));

        // A new power cut after the last one cleared pushes again.
        postNotice(f, "ups", onBattery());
        verify(alertDispatchService, times(2)).notifyParents(any(), eq("Power cut: on battery"),
                anyString(), anyString(), anyString());
    }

    @Test
    void aNormalNoticeShowsOnTheWallWithoutAPush() throws Exception {
        Family f = registerFamily();
        postNotice(f, "pool", """
                {"key": "long-run", "title": "Pool pump ran 10 h today", "severity": "normal",
                 "ttlSeconds": 3600}""");

        verify(alertDispatchService, never()).notifyParents(any(), anyString(), anyString(), anyString(), anyString());
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.notices", hasSize(1)))
                .andExpect(jsonPath("$.data.notices[0].severity").value("normal"));

        clock.advance(Duration.ofMinutes(61));
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + f.jwt()))
                .andExpect(jsonPath("$.data.notices", hasSize(0)));
    }

    @Test
    void anotherFamilysTilesStayPrivate() throws Exception {
        Family mine = registerFamily();
        Family theirs = registerFamily();
        pushWidgets(theirs, "pool", poolWidgets("Running"));
        mockMvc.perform(get("/api/extensions").header("Authorization", "Bearer " + mine.jwt()))
                .andExpect(jsonPath("$.data.widgets", hasSize(0)));
    }

    // ---- helpers -------------------------------------------------------------------------

    private record Family(String jwt, String automation) {}

    private static String poolWidgets(String state) {
        return """
                {"widgets": [{"key": "pump", "title": "Pool pump", "value": "%s", "icon": "pool", "tone": "ok"},
                             {"key": "today", "title": "Ran today", "value": "3 h 10 min", "icon": "pool",
                              "tone": "ok"}]}""".formatted(state);
    }

    private static String onBattery() {
        return """
                {"key": "on-battery", "title": "Power cut: on battery", "body": "The UPS is on battery at 87%.",
                 "severity": "high"}""";
    }

    private void pushWidgets(Family f, String source, String body) throws Exception {
        mockMvc.perform(put("/api/ext/sources/{source}/widgets", source)
                        .header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());
    }

    private void postNotice(Family f, String source, String body) throws Exception {
        mockMvc.perform(post("/api/ext/sources/{source}/notifications", source)
                        .header("Authorization", "Bearer " + f.automation())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());
    }

    private Family registerFamily() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Ext Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("ex_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String jwt = JsonPath.read(body, "$.data.token");
        String issued = mockMvc.perform(post("/api/devices").header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Home lab\", \"deviceType\": \"AUTOMATION\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Family(jwt, JsonPath.read(issued, "$.data.token"));
    }

    /** A clock the test moves forward by hand. */
    static final class MutableClock extends Clock {
        private volatile Instant now = Instant.now();

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MutableClock extensionTestClock() {
            return new MutableClock();
        }
    }
}
