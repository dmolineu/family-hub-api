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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Birthdays of relatives and friends who have no profile (user, 2026-12-10): a light
 * contact with a name, a birthday and an optional photo, shown wherever members'
 * birthdays are. Anyone in the family may add, change or remove one; no parent PIN.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class BirthdayContactIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anyoneCanAddChangeAndRemoveABirthdayContactWithoutAPin() throws Exception {
        String f = register();
        String grandma = add(f, """
                {"name": "  Grandma Rose  ", "birthday": {"month": 3, "day": 14, "year": 1950}}
                """);
        add(f, """
                {"name": "Uncle Ben", "birthday": {"month": 1, "day": 2}, "avatarUrl": "builtin:bear"}
                """);

        mockMvc.perform(get("/api/birthday-contacts").header("Authorization", auth(f)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                // A to Z by name.
                .andExpect(jsonPath("$.data[0].name").value("Grandma Rose"))
                .andExpect(jsonPath("$.data[0].birthday.month").value(3))
                .andExpect(jsonPath("$.data[0].birthday.day").value(14))
                .andExpect(jsonPath("$.data[0].birthday.year").value(1950))
                .andExpect(jsonPath("$.data[1].name").value("Uncle Ben"))
                .andExpect(jsonPath("$.data[1].birthday.year").doesNotExist())
                .andExpect(jsonPath("$.data[1].avatarUrl").value("builtin:bear"));

        mockMvc.perform(put("/api/birthday-contacts/{id}", grandma).header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Nana Rose\", \"birthday\": {\"month\": 3, \"day\": 15}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Nana Rose"))
                .andExpect(jsonPath("$.data.birthday.day").value(15))
                .andExpect(jsonPath("$.data.birthday.year").doesNotExist());

        mockMvc.perform(delete("/api/birthday-contacts/{id}", grandma).header("Authorization", auth(f)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/birthday-contacts").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].name").value("Uncle Ben"));
    }

    @Test
    void impossibleBirthdaysAndBadNamesAreRefused() throws Exception {
        String f = register();
        refused(f, "{\"name\": \"   \", \"birthday\": {\"month\": 3, \"day\": 14}}");
        refused(f, "{\"name\": \"" + "a".repeat(61) + "\", \"birthday\": {\"month\": 3, \"day\": 14}}");
        refused(f, "{\"name\": \"No date\"}");
        refused(f, "{\"name\": \"Bad date\", \"birthday\": {\"month\": 2, \"day\": 30}}");
        refused(f, "{\"name\": \"Future\", \"birthday\": {\"month\": 1, \"day\": 1, \"year\": 2999}}");
        refused(f, "{\"name\": \"Bad photo\", \"birthday\": {\"month\": 1, \"day\": 1}, \"avatarUrl\": \"ftp://x\"}");
        // 29 February is a real birthday without a year.
        add(f, "{\"name\": \"Leap\", \"birthday\": {\"month\": 2, \"day\": 29}}");
    }

    @Test
    void anotherFamilysContactsAreOffLimits() throws Exception {
        String f = register();
        String other = register();
        String mine = add(f, "{\"name\": \"Grandma\", \"birthday\": {\"month\": 3, \"day\": 14}}");

        mockMvc.perform(get("/api/birthday-contacts").header("Authorization", auth(other)))
                .andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(put("/api/birthday-contacts/{id}", mine).header("Authorization", auth(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Taken\", \"birthday\": {\"month\": 1, \"day\": 1}}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/birthday-contacts/{id}", mine).header("Authorization", auth(other)))
                .andExpect(status().isNotFound());
    }

    @Test
    void aBackupCarriesTheContactsAndARestoreBringsThemBack() throws Exception {
        String f = register();
        add(f, "{\"name\": \"Grandma\", \"birthday\": {\"month\": 3, \"day\": 14, \"year\": 1950}}");

        String backup = mockMvc.perform(get("/api/backup").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.birthdayContacts", hasSize(1)))
                .andExpect(jsonPath("$.birthdayContacts[0].name").value("Grandma"))
                .andReturn().getResponse().getContentAsString();
        add(f, "{\"name\": \"Added after the backup\", \"birthday\": {\"month\": 5, \"day\": 5}}");

        mockMvc.perform(post("/api/backup/restore").header("Authorization", auth(f))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(backup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.birthdayContacts").value(1));
        mockMvc.perform(get("/api/birthday-contacts").header("Authorization", auth(f)))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].name").value("Grandma"))
                .andExpect(jsonPath("$.data[0].birthday.year").value(1950));
    }

    private String add(String token, String json) throws Exception {
        String body = mockMvc.perform(post("/api/birthday-contacts").header("Authorization", auth(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private void refused(String token, String json) throws Exception {
        mockMvc.perform(post("/api/birthday-contacts").header("Authorization", auth(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());
    }

    private String register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Birthday Family",
                                 "members": [{"name": "Mom", "color": "coral"}, {"name": "Maya", "color": "teal"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("bc_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    private String auth(String token) {
        return "Bearer " + token;
    }
}
