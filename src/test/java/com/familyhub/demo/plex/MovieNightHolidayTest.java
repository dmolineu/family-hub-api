package com.familyhub.demo.plex;

import com.familyhub.demo.config.PlexProperties;
import com.familyhub.demo.plex.MovieNightService.Filter;
import com.familyhub.demo.plex.MovieNightService.Movie;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which movies the Holiday filter finds (user, 2026-12-14: "there are many more"). Plex's
 * library list gives at most two genres a movie, usually Family or Comedy, so a genre or
 * title alone misses most Christmas movies. So every movie in a library named for the
 * holidays counts, and so does one whose summary names a holiday. The bare word "holiday"
 * in a summary does not: there it as often means a vacation.
 */
class MovieNightHolidayTest {

    private static PlexMovie movie(String title, String summary, List<String> genres, String library) {
        return new PlexMovie(title, title, 2020, 90, "PG", summary, false, genres, List.of(), null, library);
    }

    private static List<String> holidayTitles(List<PlexMovie> library) {
        PlexProperties properties = new PlexProperties();
        properties.setUrl("https://plex.test:32400");
        properties.setToken("family-token");
        PlexClient plex = new PlexClient() {
            @Override
            public List<PlexMovie> movies() {
                return library;
            }

            @Override
            public Optional<PlexImage> poster(String thumbPath) {
                return Optional.empty();
            }
        };
        return new MovieNightService(plex, properties, Clock.systemUTC())
                .movies(new Filter(null, false, true)).stream().map(Movie::title).toList();
    }

    @Test
    void everyMovieInAChristmasLibraryCounts() {
        assertThat(holidayTitles(List.of(
                movie("The Man with the Bag", "Santa's bag is stolen.", List.of("Action", "Comedy"), "Christmas Movies"),
                movie("Die Hard", "A cop fights terrorists.", List.of("Action"), "Holiday Films"),
                movie("Moana", "A voyage across the ocean.", List.of("Animation"), "Kids/Family Movies"))))
                .containsExactly("Die Hard", "The Man with the Bag");
    }

    @Test
    void aSummaryThatNamesAHolidayCounts() {
        assertThat(holidayTitles(List.of(
                movie("Home Alone", "Left behind when his family flies to Paris for Christmas.", List.of("Comedy", "Family"), "Movies - Small"),
                movie("Eight Crazy Nights", "A Hanukkah tale.", List.of("Animation"), null),
                movie("Hocus Pocus", "Three witches return on Halloween night.", List.of("Comedy"), null),
                movie("Free Birds", "Two turkeys travel back to the first Thanksgiving.", List.of("Animation"), null))))
                .containsExactly("Eight Crazy Nights", "Free Birds", "Hocus Pocus", "Home Alone");
    }

    @Test
    void aSummaryHolidayThatMeansAVacationDoesNot() {
        assertThat(holidayTitles(List.of(
                movie("Babe", "A pig on a farm, and a holiday by the sea.", List.of("Family", "Comedy"), "Kids/Family Movies"))))
                .isEmpty();
    }

    @Test
    void titlesGenresAndCollectionsStillCount() {
        assertThat(holidayTitles(List.of(
                movie("Arthur Christmas", null, List.of("Animation"), null),
                movie("The Polar Express", null, List.of("Holiday"), null),
                new PlexMovie("Elf", "Elf", 2003, 97, "PG", null, false, List.of("Comedy"), List.of("Xmas"), null, null))))
                .containsExactly("Arthur Christmas", "Elf", "The Polar Express");
    }
}
