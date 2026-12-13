package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.weather.DetailedForecast;
import com.familyhub.demo.weather.GeoLocation;
import com.jayway.jsonpath.JsonPath;
import com.familyhub.demo.weather.WeatherProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Saved weather places: a parent's PIN to add, remove or make one the default (user, 2026-12-11). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@ActiveProfiles("test")
class WeatherPlacesIntegrationTest {
    private static final String PASSWORD = "password123";
    private static final String MOM_PIN = "4321";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WeatherProvider weatherProvider;

    @Test
    void placesNeedAParentPinAndTheDefaultCanBeSwapped() throws Exception {
        given(weatherProvider.geocode("San Diego")).willReturn(Optional.of(
                new GeoLocation("San Diego", "California", "United States", 32.7678, -117.0231, "America/Los_Angeles")));
        given(weatherProvider.geocode("Omaha, NE")).willReturn(Optional.of(
                new GeoLocation("Omaha", "Nebraska", "United States", 41.2565, -95.9345, "America/Chicago")));
        given(weatherProvider.detailedForecast(41.2565, -95.9345)).willReturn(sampleDetail());

        String[] f = familyWithPin();
        String auth = "Bearer " + f[0];
        String momId = f[1];

        String pass = JsonPath.read(mockMvc.perform(post("/api/family/unlock").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"%s\", \"pin\": \"%s\"}".formatted(momId, MOM_PIN)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.pass");

        mockMvc.perform(put("/api/family").header("Authorization", auth)
                        .header("X-Parent-Pass", pass)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weatherLocation\": \"San Diego\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/weather/places").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addBody("Omaha, NE", momId, "0000")))
                .andExpect(status().isForbidden());

        String added = mockMvc.perform(post("/api/weather/places").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addBody("Omaha, NE", momId, MOM_PIN)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Omaha, Nebraska"))
                .andReturn().getResponse().getContentAsString();
        String omahaId = JsonPath.read(added, "$.data.id");

        mockMvc.perform(get("/api/weather/places").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("San Diego, California"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[1].name").value("Omaha, Nebraska"));

        mockMvc.perform(get("/api/weather/detail").param("place", omahaId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location").value("Omaha, Nebraska"))
                .andExpect(jsonPath("$.data.timezone").value("America/Chicago"));

        // Making Omaha the default keeps San Diego as a saved place.
        String swapped = mockMvc.perform(post("/api/weather/places/{id}/default", omahaId).header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pinBody(momId, MOM_PIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Omaha, Nebraska"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[1].name").value("San Diego, California"))
                .andReturn().getResponse().getContentAsString();
        String sanDiegoId = JsonPath.read(swapped, "$.data[1].id");

        mockMvc.perform(get("/api/family").header("Authorization", auth))
                .andExpect(jsonPath("$.data.weatherLocation").value("Omaha, Nebraska"));

        mockMvc.perform(delete("/api/weather/places/{id}", sanDiegoId).header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pinBody(momId, MOM_PIN)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/weather/places").header("Authorization", auth))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    private static String addBody(String query, String momId, String pin) {
        return "{\"query\": \"" + query + "\", \"approverMemberId\": \"" + momId + "\", \"pin\": \"" + pin + "\"}";
    }

    private static String pinBody(String momId, String pin) {
        return "{\"approverMemberId\": \"" + momId + "\", \"pin\": \"" + pin + "\"}";
    }

    /** A family whose first member (a parent) has a PIN; returns its token and that member's id. */
    private String[] familyWithPin() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s", "familyName": "Places Family",
                                 "members": [{"name": "Mom", "color": "coral"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("wp_" + UUID.randomUUID().toString().substring(0, 8), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.data.token");
        String momId = JsonPath.read(body, "$.data.family.members[0].id");
        mockMvc.perform(put("/api/family/members/{id}/pin", momId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"" + PASSWORD + "\", \"pin\": \"" + MOM_PIN + "\"}"))
                .andExpect(status().isNoContent());
        return new String[]{token, momId};
    }

    private static DetailedForecast sampleDetail() {
        return new DetailedForecast(
                Instant.parse("2026-12-11T21:00:00Z"),
                "America/Chicago",
                new DetailedForecast.Current(32.6, 25.9, 81, 11.8, 20.6, 312, 1.6, 0.02, 71, true),
                List.of(new DetailedForecast.Hour(LocalDateTime.of(2026, 12, 11, 15, 0), 32.6, 71, true, 40)),
                List.of(new DetailedForecast.Day(LocalDate.of(2026, 12, 11), 73, 35.9, 21.7, 55, 0.13, 2.7, 17.6,
                        LocalDateTime.of(2026, 12, 11, 7, 40), LocalDateTime.of(2026, 12, 11, 16, 54))));
    }
}
