package com.familyhub.demo.seerr;

/**
 * A movie found in Seerr's search.
 *
 * @param tmdbId   The Movie Database id, which Seerr requests by
 * @param year     from the release date, or null
 * @param overview a short summary, or null
 * @param status   "available" (on Plex already), "requested" (asked for, not here yet) or "none"
 * @param posterPath the poster's name at TMDB, e.g. "/abc.jpg", for {@link SeerrClient#poster}, or null
 */
public record SeerrMovie(int tmdbId, String title, Integer year, String overview, String status,
                         String posterPath) {
}
