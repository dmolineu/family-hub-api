package com.familyhub.demo.seerr;

import java.util.List;

/** Seerr's search and request API, used with the server's API key. */
public interface SeerrClient {
    /** Movies (never shows or people) matching the words, in Seerr's order. */
    List<SeerrMovie> search(String query);

    /**
     * Asks Seerr for a movie. A movie Seerr already has a request for counts as sent.
     *
     * @throws org.springframework.web.client.RestClientException when Seerr refuses or does not answer
     */
    void request(int tmdbId);
}
