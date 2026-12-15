package com.familyhub.demo.plex;

import com.familyhub.demo.config.PlexProperties;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Movie Night: the family's Plex movies, filtered for tonight. The list is kept for ten
 * minutes, because a whole library is one slow call and a family flicks the filters
 * several times while choosing.
 */
@Slf4j
@Service
public class MovieNightService {
    static final Duration CACHE_FOR = Duration.ofMinutes(10);
    /** Genre, collection, title or library words that make a movie a holiday one. */
    private static final Pattern HOLIDAY = Pattern.compile(
            "christmas|holiday|xmas|santa|hanukkah|thanksgiving|halloween", Pattern.CASE_INSENSITIVE);
    /**
     * Summary words that make a movie a holiday one. Plex's library list gives at most two
     * genres a movie, so most Christmas movies are found only by their summary. Not
     * "holiday", which in a summary as often means a vacation, nor "santa" (Santa Monica).
     */
    private static final Pattern HOLIDAY_SUMMARY = Pattern.compile(
            "christmas|xmas|hanukkah|thanksgiving|halloween", Pattern.CASE_INSENSITIVE);
    private static final Pattern RATING_KEY = Pattern.compile("\\d{1,12}");

    /**
     * A movie as the wall shows it.
     *
     * @param holiday   a holiday genre, collection, title or library, or a summary naming a holiday
     * @param hasPoster a poster can be fetched from /movies/{key}/poster
     */
    public record Movie(String ratingKey, String title, Integer year, int minutes, String contentRating,
                        String summary, boolean watched, boolean holiday, boolean hasPoster) {
    }

    /** Tonight's filters; null means "any". */
    public record Filter(Integer maxMinutes, boolean unwatchedOnly, boolean holidayOnly) {
    }

    private record Cached(List<PlexMovie> movies, Instant at) {
    }

    private final PlexClient plexClient;
    private final PlexProperties properties;
    private final Clock clock;
    private volatile Cached cached;

    /**
     * @param plexClient reads Plex
     * @param properties whether Movie Night is set up
     * @param clock      ages the cached list
     */
    public MovieNightService(PlexClient plexClient, PlexProperties properties, Clock clock) {
        this.plexClient = plexClient;
        this.properties = properties;
        this.clock = clock;
    }

    /** True once Plex's address and the family token are set. */
    public boolean enabled() {
        return properties.isEnabled();
    }

    /**
     * Movies matching the filter, by title.
     *
     * @throws ServiceUnavailableException when Movie Night is not set up or Plex does not answer (503)
     */
    public List<Movie> movies(Filter filter) {
        Stream<Movie> movies = library().stream().map(MovieNightService::toMovie);
        if (filter.maxMinutes() != null) {
            movies = movies.filter(m -> m.minutes() > 0 && m.minutes() <= filter.maxMinutes());
        }
        if (filter.unwatchedOnly()) {
            movies = movies.filter(m -> !m.watched());
        }
        if (filter.holidayOnly()) {
            movies = movies.filter(Movie::holiday);
        }
        return movies.sorted(Comparator.comparing(m -> sortTitle(m.title()))).toList();
    }

    /**
     * A movie's poster.
     *
     * @throws ResourceNotFoundException for a movie not in the family's libraries, or one with no poster (404)
     */
    public PlexImage poster(String ratingKey) {
        if (ratingKey == null || !RATING_KEY.matcher(ratingKey).matches()) {
            throw new ResourceNotFoundException("Poster for movie " + ratingKey);
        }
        // Only posters of movies in the family's own list: the key never reaches Plex raw.
        PlexMovie movie = library().stream()
                .filter(m -> ratingKey.equals(m.ratingKey()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Poster for movie " + ratingKey));
        if (movie.thumbPath() == null) {
            throw new ResourceNotFoundException("Poster for movie " + ratingKey);
        }
        try {
            return plexClient.poster(movie.thumbPath())
                    .orElseThrow(() -> new ResourceNotFoundException("Poster for movie " + ratingKey));
        } catch (RestClientException e) {
            log.warn("Plex poster failed, ratingKey={}: {}", ratingKey, e.getMessage());
            throw new ServiceUnavailableException("Plex did not send the poster.", e);
        }
    }

    private List<PlexMovie> library() {
        if (!enabled()) {
            throw new ServiceUnavailableException("Movie Night is not set up.");
        }
        Cached now = cached;
        Instant at = Instant.now(clock);
        if (now != null && now.at().plus(CACHE_FOR).isAfter(at)) {
            return now.movies();
        }
        try {
            List<PlexMovie> movies = List.copyOf(plexClient.movies());
            cached = new Cached(movies, at);
            return movies;
        } catch (RestClientException e) {
            log.warn("Plex library read failed: {}", e.getMessage());
            if (now != null) {
                // An older list beats an error while the family is choosing.
                return now.movies();
            }
            throw new ServiceUnavailableException("Plex did not answer.", e);
        }
    }

    private static Movie toMovie(PlexMovie m) {
        boolean holiday = Stream.of(m.genres().stream(), m.collections().stream(),
                        Optional.ofNullable(m.title()).stream(), Optional.ofNullable(m.library()).stream())
                .flatMap(tags -> tags)
                .anyMatch(tag -> HOLIDAY.matcher(tag).find())
                || (m.summary() != null && HOLIDAY_SUMMARY.matcher(m.summary()).find());
        return new Movie(m.ratingKey(), m.title(), m.year(), m.minutes(), m.contentRating(), m.summary(),
                m.watched(), holiday, m.thumbPath() != null);
    }

    /** "The Polar Express" sorts under P, as Plex sorts it. */
    private static String sortTitle(String title) {
        String lower = title == null ? "" : title.toLowerCase(Locale.ROOT);
        for (String article : new String[]{"the ", "a ", "an "}) {
            if (lower.startsWith(article)) {
                return lower.substring(article.length());
            }
        }
        return lower;
    }
}
