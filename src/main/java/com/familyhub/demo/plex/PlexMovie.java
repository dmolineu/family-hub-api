package com.familyhub.demo.plex;

import java.util.List;

/**
 * One movie as Plex lists it.
 *
 * @param ratingKey   Plex's id for it
 * @param minutes     running time, rounded down
 * @param watched     the managed user has watched it at least once
 * @param thumbPath   Plex's poster path, or null when it has none
 */
public record PlexMovie(String ratingKey, String title, Integer year, int minutes, String contentRating,
                        String summary, boolean watched, List<String> genres, List<String> collections,
                        String thumbPath) {
}
