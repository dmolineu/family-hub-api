package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.plex.MovieNightService;
import com.familyhub.demo.plex.MovieNightService.Filter;
import com.familyhub.demo.plex.MovieNightService.Movie;
import com.familyhub.demo.plex.PlexImage;
import com.familyhub.demo.seerr.MovieAskService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Movie Night: the family's Plex movies and their posters. */
@RestController
@RequestMapping("/api/movie-night")
public class MovieNightController {
    private final MovieNightService movieNightService;
    private final MovieAskService movieAskService;

    /**
     * @param movieNightService reads and filters the family's Plex movies
     * @param movieAskService   asks Seerr for movies the family does not have
     */
    public MovieNightController(MovieNightService movieNightService, MovieAskService movieAskService) {
        this.movieNightService = movieNightService;
        this.movieAskService = movieAskService;
    }

    /**
     * Whether Movie Night is set up (the wall hides it until it is) and whether asking for
     * a new movie through Seerr is (the wall hides that until it is).
     */
    @GetMapping("/config")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> config() {
        return ResponseEntity.ok(new ApiResponse<>(Map.of(
                "enabled", movieNightService.enabled(),
                "asksEnabled", movieAskService.enabled()), ""));
    }

    /** Movies matching tonight's filters, by title. */
    @GetMapping("/movies")
    public ResponseEntity<ApiResponse<List<Movie>>> movies(
            @RequestParam(required = false) Integer maxMinutes,
            @RequestParam(defaultValue = "false") boolean unwatched,
            @RequestParam(defaultValue = "false") boolean holiday) {
        return ResponseEntity.ok(new ApiResponse<>(
                movieNightService.movies(new Filter(maxMinutes, unwatched, holiday)), ""));
    }

    /** A movie's poster, fetched through this server so the Plex token never reaches a browser. */
    @GetMapping("/movies/{ratingKey}/poster")
    public ResponseEntity<byte[]> poster(@PathVariable String ratingKey) {
        PlexImage image = movieNightService.poster(ratingKey);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(image.bytes());
    }
}
