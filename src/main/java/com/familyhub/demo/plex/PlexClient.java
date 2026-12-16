package com.familyhub.demo.plex;

import java.util.List;
import java.util.Optional;

/** Reads the family's Plex movie libraries with the managed user's token. */
public interface PlexClient {
    /** Every movie in every movie library the token can see, but for the skipped folders. */
    List<PlexMovie> movies();

    /** A small copy of a poster, or empty when Plex has none. */
    Optional<PlexImage> poster(String thumbPath);
}
