package com.familyhub.demo.seerr;

import java.util.List;
import java.util.Optional;

/** Seerr's search and request API, used with the server's API key. */
public interface SeerrClient {
    /** Movies (never shows or people) matching the words, in Seerr's order. */
    List<SeerrMovie> search(String query);

    /**
     * A found movie's poster, fetched by Seerr from TMDB, so no browser in the house
     * contacts TMDB itself.
     *
     * @param posterPath {@link SeerrMovie#posterPath}
     * @return the image, or empty when Seerr has none
     * @throws org.springframework.web.client.RestClientException when Seerr refuses or does not answer
     */
    Optional<SeerrImage> poster(String posterPath);

    /**
     * Asks Seerr for a movie. A movie Seerr already has a request for counts as sent.
     *
     * @throws org.springframework.web.client.RestClientException when Seerr refuses or does not answer
     */
    void request(int tmdbId);
}
