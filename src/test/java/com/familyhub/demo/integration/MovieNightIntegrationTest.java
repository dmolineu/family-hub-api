package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.plex.PlexClient;
import com.familyhub.demo.plex.PlexImage;
import com.familyhub.demo.plex.PlexMovie;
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
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Movie Night (plan PLAN-2026-12-13-phase5.md, step 4): the family's Plex movies, read
 * with a managed (family) user's token so the owner's libraries never show, filtered by
 * length, unwatched and holiday, with posters fetched through this server so the token
 * never reaches a browser.
 */
@SpringBootTest(properties = {"plex.url=https://plex.test:32400", "plex.token=family-token"})
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovieNightIntegrationTest.FakePlexConfig.class})
@ActiveProfiles("test")
class MovieNightIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void saysItIsSetUp() throws Exception {
        mockMvc.perform(get("/api/movie-night/config").header("Authorization", "Bearer " + register()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
    }

    @Test
    void listsMoviesByTitle() throws Exception {
        mockMvc.perform(get("/api/movie-night/movies").header("Authorization", "Bearer " + register()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].title", contains("Elf", "Moana", "Paddington 2", "The Polar Express")))
                .andExpect(jsonPath("$.data[0].minutes").value(97))
                .andExpect(jsonPath("$.data[0].watched").value(true))
                .andExpect(jsonPath("$.data[0].holiday").value(true))
                .andExpect(jsonPath("$.data[0].hasPoster").value(true));
    }

    @Test
    void filtersByLengthUnwatchedAndHoliday() throws Exception {
        String jwt = register();
        mockMvc.perform(get("/api/movie-night/movies").header("Authorization", "Bearer " + jwt)
                        .param("maxMinutes", "100"))
                .andExpect(jsonPath("$.data[*].title", contains("Elf", "The Polar Express")));
        mockMvc.perform(get("/api/movie-night/movies").header("Authorization", "Bearer " + jwt)
                        .param("unwatched", "true"))
                .andExpect(jsonPath("$.data[*].title", contains("Moana", "Paddington 2", "The Polar Express")));
        mockMvc.perform(get("/api/movie-night/movies").header("Authorization", "Bearer " + jwt)
                        .param("holiday", "true"))
                .andExpect(jsonPath("$.data[*].title", contains("Elf", "The Polar Express")));
        mockMvc.perform(get("/api/movie-night/movies").header("Authorization", "Bearer " + jwt)
                        .param("holiday", "true").param("unwatched", "true").param("maxMinutes", "120"))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].title").value("The Polar Express"));
    }

    @Test
    void servesPostersWithoutTheToken() throws Exception {
        String jwt = register();
        mockMvc.perform(get("/api/movie-night/movies/{key}/poster", "101").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(new byte[]{9, 9, 9}));
        mockMvc.perform(get("/api/movie-night/movies/{key}/poster", "102").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/movie-night/movies/{key}/poster", "999").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNotFound());
    }

    @Test
    void needsASignIn() throws Exception {
        mockMvc.perform(get("/api/movie-night/movies")).andExpect(status().isUnauthorized());
    }

    private String register() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "TestPassword123!", "familyName": "Movie Family",
                                 "members": [{"name": "Mom", "color": "coral"}],
                                 "timezone": "America/Los_Angeles", "starterRecipes": false}
                                """.formatted("mn_" + UUID.randomUUID().toString().substring(0, 8))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @TestConfiguration
    static class FakePlexConfig {
        @Bean
        @Primary
        PlexClient fakePlexClient() {
            return new PlexClient() {
                @Override
                public List<PlexMovie> movies() {
                    return List.of(
                            new PlexMovie("102", "Paddington 2", 2017, 104, "PG", null, false,
                                    List.of("Comedy"), List.of(), null),
                            new PlexMovie("101", "Elf", 2003, 97, "PG", "A human raised by elves.", true,
                                    List.of("Comedy"), List.of("Christmas"), "/t/101"),
                            new PlexMovie("104", "The Polar Express", 2004, 100, "G", null, false,
                                    List.of("Animation", "Holiday"), List.of(), "/t/104"),
                            new PlexMovie("105", "Moana", 2016, 107, "PG", null, false,
                                    List.of("Animation"), List.of(), "/t/105"));
                }

                @Override
                public Optional<PlexImage> poster(String thumbPath) {
                    return "/t/101".equals(thumbPath)
                            ? Optional.of(new PlexImage(new byte[]{9, 9, 9}, "image/jpeg"))
                            : Optional.empty();
                }
            };
        }
    }
}
