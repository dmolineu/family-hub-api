package com.familyhub.demo.integration;

import com.familyhub.demo.plex.PlexClient;
import com.familyhub.demo.plex.PlexImage;
import com.familyhub.demo.plex.PlexMovie;
import com.familyhub.demo.seerr.SeerrClient;
import com.familyhub.demo.seerr.SeerrImage;
import com.familyhub.demo.seerr.SeerrMovie;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.ResourceAccessException;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A fake Plex and a fake Seerr for the Movie Night tests, and a fake thermostat for
 * {@link ThermostatIntegrationTest}. The test classes import this one
 * config with the same properties ({@link #PROPERTIES}), so they share one Spring context:
 * every distinct context keeps its own pool of database connections, and the test database
 * allows only so many.
 */
@TestConfiguration
class MovieNightFakes {
    static final String PLEX_URL = "plex.url=https://plex.test:32400";
    static final String PLEX_TOKEN = "plex.token=family-token";
    static final String SEERR_URL = "seerr.url=http://seerr.test:5055";
    static final String SEERR_KEY = "seerr.api-key=seerr-key";
    /** TMDB ids the fake Seerr was asked for; a test clears it first. */
    static final List<Integer> SENT = new CopyOnWriteArrayList<>();
    /** When set, the fake Seerr refuses every request as if it were down. */
    static final AtomicBoolean SEERR_DOWN = new AtomicBoolean();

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

        @Bean
        @Primary
        SeerrClient fakeSeerrClient() {
            return new SeerrClient() {
                @Override
                public List<SeerrMovie> search(String query) {
                    return List.of(new SeerrMovie(10719, "Elf", 2003, null, "available", "/elf.jpg"),
                            new SeerrMovie(20, "Elf Again", 2004, null, "none", null));
                }

                @Override
                public Optional<SeerrImage> poster(String posterPath) {
                    if (MovieNightFakes.SEERR_DOWN.get()) {
                        throw new ResourceAccessException("Seerr is down");
                    }
                    return "/elf.jpg".equals(posterPath)
                            ? Optional.of(new SeerrImage(new byte[]{7, 7}, "image/jpeg"))
                            : Optional.empty();
                }

                @Override
                public void request(int tmdbId) {
                    if (MovieNightFakes.SEERR_DOWN.get()) {
                        throw new ResourceAccessException("Seerr is down");
                    }
                    MovieNightFakes.SENT.add(tmdbId);
                }
            };
        }

        @Bean
        @Primary
        FakeThermostatClient fakeThermostatClient() {
            return new FakeThermostatClient();
        }
}
