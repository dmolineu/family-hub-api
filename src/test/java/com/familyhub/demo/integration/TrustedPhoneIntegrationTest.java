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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A parent's own phone (user, 2026-12-14): one PIN makes it trusted, and from then on it
 * gets its passes without a PIN. Those passes do everything a PIN's pass does, except the
 * system changes the user listed and deleting photos; for these the server itself still
 * wants a typed PIN, whatever the app shows.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class TrustedPhoneIntegrationTest {
    private static final String PASSWORD = "TestPassword123!";
    private static final String MOM_PIN = "2468";
    private static final String DAD_PIN = "1357";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private record Family(String jwt, String momId, String dadId, String mayaId) {}

    private record Phone(String id, String token) {}

    @Test
    void trustingAPhoneNeedsATypedPin() throws Exception {
        Family f = register();
        mockMvc.perform(auth(f, post("/api/family/trusted-phones")).content("{\"label\": \"Pixel\"}"))
                .andExpect(status().isForbidden());
        String fromPhone = phonePass(f, trust(f));
        mockMvc.perform(auth(f, post("/api/family/trusted-phones")).content("{\"label\": \"Second\"}")
                        .header("X-Parent-Pass", fromPhone))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PIN_REQUIRED"));
    }

    @Test
    void aTrustedPhoneGetsItsPassWithoutAPin() throws Exception {
        Family f = register();
        Phone phone = trust(f);
        assertThat(phone.token()).startsWith("tp_");
        String pass = phonePass(f, phone);

        // As a pass in place of the PIN, and as the header.
        mockMvc.perform(auth(f, post("/api/chores/approvals/pending"))
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(f.momId(), pass)))
                .andExpect(status().isOk());
        mockMvc.perform(auth(f, post("/api/rewards/manage"))
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(f.momId(), pass)))
                .andExpect(status().isOk());
        mockMvc.perform(auth(f, put("/api/family")).header("X-Parent-Pass", pass)
                        .content("{\"name\": \"New Name\"}"))
                .andExpect(status().isOk());
        // It is Mom's phone: it cannot act as Dad.
        mockMvc.perform(auth(f, post("/api/chores/approvals/pending"))
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(f.dadId(), pass)))
                .andExpect(status().isForbidden());
    }

    @Test
    void systemChangesAndDeletingPhotosStillWantATypedPin() throws Exception {
        Family f = register();
        String pass = phonePass(f, trust(f));
        for (Map.Entry<String, MockHttpServletRequestBuilder> step : pinOnly(f, pass).entrySet()) {
            mockMvc.perform(step.getValue().header("X-Parent-Pass", pass))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).as(step.getKey()).isEqualTo(403))
                    .andExpect(jsonPath("$.code").value("PIN_REQUIRED"));
        }
        // Nothing happened, and the same steps go past the PIN check with a typed one.
        mockMvc.perform(auth(f, get("/api/family"))).andExpect(jsonPath("$.data.members", hasSize(3)));
        String typed = typedPass(f, f.momId(), MOM_PIN);
        for (Map.Entry<String, MockHttpServletRequestBuilder> step : pinOnly(f, typed).entrySet()) {
            mockMvc.perform(step.getValue().header("X-Parent-Pass", typed))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).as(step.getKey()).isNotEqualTo(403));
        }
    }

    /** Every step the user kept behind the PIN, ending with the one that ends the family. */
    private Map<String, MockHttpServletRequestBuilder> pinOnly(Family f, String proof) throws Exception {
        String approver = "{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(f.momId(), proof);
        Map<String, MockHttpServletRequestBuilder> steps = new LinkedHashMap<>();
        steps.put("add a person", auth(f, post("/api/family/members")).content("{\"name\": \"Leo\", \"color\": \"orange\"}"));
        steps.put("remove a person", auth(f, delete("/api/family/members/{id}", f.mayaId())));
        steps.put("add a device", auth(f, post("/api/devices")).content("{\"name\": \"Wall\", \"deviceType\": \"KIOSK\"}"));
        steps.put("remove a device", auth(f, delete("/api/devices/{id}", UUID.randomUUID())));
        steps.put("pair a wall", auth(f, post("/api/devices/pair/approve")).content("{\"code\": \"000-000\"}"));
        steps.put("add an authenticator", auth(f, post("/api/family/members/{id}/authenticator", f.momId())).content(approver));
        // Dad's: removing a parent's app ends that parent's own passes.
        steps.put("remove an authenticator", auth(f, post("/api/family/members/{id}/authenticator/remove", f.dadId())).content(approver));
        steps.put("delete a photo", auth(f, delete("/api/photos/{id}", UUID.randomUUID())));
        String backup = mockMvc.perform(auth(f, get("/api/backup"))).andReturn().getResponse().getContentAsString();
        steps.put("restore a backup", auth(f, post("/api/backup/restore")).content(backup));
        steps.put("delete the family", auth(f, delete("/api/family")));
        return steps;
    }

    @Test
    void removingAPhoneCutsItOffAtOnce() throws Exception {
        Family f = register();
        Phone phone = trust(f);
        String pass = phonePass(f, phone);
        mockMvc.perform(auth(f, get("/api/family/trusted-phones")))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].label").value("Pixel"))
                .andExpect(jsonPath("$.data[0].memberId").value(f.momId()))
                .andExpect(jsonPath("$.data[0].lastUsedAt").isNotEmpty())
                .andExpect(jsonPath("$.data[0].token").doesNotExist());
        mockMvc.perform(auth(f, delete("/api/family/trusted-phones/{id}", phone.id())))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(f, delete("/api/family/trusted-phones/{id}", phone.id())).header("X-Parent-Pass", pass))
                .andExpect(status().isNoContent());
        expectCutOff(f, phone, pass);
        mockMvc.perform(auth(f, get("/api/family/trusted-phones"))).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void changingThePinCutsOffThatParentsPhonesOnly() throws Exception {
        Family f = register();
        Phone moms = trust(f);
        Phone dads = trust(f, f.dadId(), DAD_PIN);
        String pass = phonePass(f, moms);
        setPin(f, f.momId(), "9753");
        expectCutOff(f, moms, pass);
        phonePass(f, dads);
    }

    @Test
    void aParentMadeAKidLosesTheirPhones() throws Exception {
        Family f = register();
        Phone dads = trust(f, f.dadId(), DAD_PIN);
        String pass = phonePass(f, dads);
        mockMvc.perform(auth(f, put("/api/family/members/{id}/role", f.dadId()))
                        .content("{\"role\": \"KID\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        expectCutOff(f, dads, pass);
    }

    @Test
    void anotherFamilysPhoneIsWorthNothing() throws Exception {
        Family mine = register();
        Family theirs = register();
        Phone phone = trust(mine);
        mockMvc.perform(auth(theirs, post("/api/family/trusted-phones/unlock"))
                        .content("{\"token\": \"" + phone.token() + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(theirs, delete("/api/family/trusted-phones/{id}", phone.id()))
                        .header("X-Parent-Pass", typedPass(theirs, theirs.momId(), MOM_PIN)))
                .andExpect(status().isNotFound());
        phonePass(mine, phone);
    }

    @Test
    void theSecretIsStoredOnlyAsAHash() throws Exception {
        Family f = register();
        Phone phone = trust(f);
        String stored = jdbc.queryForObject("SELECT token_hash FROM trusted_phone WHERE id = ?::uuid", String.class, phone.id());
        assertThat(stored).hasSize(64).doesNotContain(phone.token());
    }

    private void expectCutOff(Family f, Phone phone, String oldPass) throws Exception {
        mockMvc.perform(auth(f, post("/api/family/trusted-phones/unlock")).content("{\"token\": \"" + phone.token() + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(f, put("/api/family")).header("X-Parent-Pass", oldPass).content("{\"name\": \"Late\"}"))
                .andExpect(status().isForbidden());
    }

    private Phone trust(Family f) throws Exception {
        return trust(f, f.momId(), MOM_PIN);
    }

    private Phone trust(Family f, String memberId, String pin) throws Exception {
        String body = mockMvc.perform(auth(f, post("/api/family/trusted-phones")).content("{\"label\": \"Pixel\"}")
                        .header("X-Parent-Pass", typedPass(f, memberId, pin)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberId").value(memberId))
                .andReturn().getResponse().getContentAsString();
        return new Phone(JsonPath.read(body, "$.data.id"), JsonPath.read(body, "$.data.token"));
    }

    private String phonePass(Family f, Phone phone) throws Exception {
        String body = mockMvc.perform(auth(f, post("/api/family/trusted-phones/unlock"))
                        .content("{\"token\": \"" + phone.token() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pass", startsWith("pp_")))
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
    }

    private String typedPass(Family f, String memberId, String pin) throws Exception {
        String body = mockMvc.perform(auth(f, post("/api/family/unlock"))
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(memberId, pin)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.pass");
    }

    private void setPin(Family f, String memberId, String pin) throws Exception {
        mockMvc.perform(auth(f, put("/api/family/members/{id}/pin", memberId))
                        .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + pin + "\"}"))
                .andExpect(status().isNoContent());
    }

    private static MockHttpServletRequestBuilder auth(Family f, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + f.jwt()).contentType(MediaType.APPLICATION_JSON);
    }

    private Family register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Phone Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Dad", "color": "green"},
                                             {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("tp_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Family f = new Family(JsonPath.read(body, "$.data.token"), JsonPath.read(body, "$.data.family.members[0].id"),
                JsonPath.read(body, "$.data.family.members[1].id"), JsonPath.read(body, "$.data.family.members[2].id"));
        setPin(f, f.momId(), MOM_PIN);
        setPin(f, f.dadId(), DAD_PIN);
        return f;
    }
}
