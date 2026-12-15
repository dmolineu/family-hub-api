package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.MovieAskDtos.AskRequest;
import com.familyhub.demo.dto.MovieAskDtos.AskResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.seerr.MovieAskService;
import com.familyhub.demo.seerr.SeerrImage;
import com.familyhub.demo.seerr.SeerrMovie;
import com.familyhub.demo.service.ParentPinService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Movie Night's "ask for a movie", through the family's Seerr. */
@RestController
@RequestMapping("/api/movie-night/asks")
public class MovieAskController {
    private final MovieAskService askService;

    /** @param askService searches Seerr and keeps the asks */
    public MovieAskController(MovieAskService askService) {
        this.askService = askService;
    }

    /** Movies matching the words, with whether the family has or asked for each already. */
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<List<SeerrMovie>>> search(@RequestParam(required = false) String query) {
        return ResponseEntity.ok(new ApiResponse<>(askService.search(query), ""));
    }

    /** A found movie's poster, fetched through this server and Seerr, so no browser contacts TMDB. */
    @GetMapping("/poster")
    public ResponseEntity<byte[]> poster(@RequestParam String path) {
        SeerrImage image = askService.poster(path);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(image.bytes());
    }

    /** Waiting asks, then the last week's sent and declined ones, newest first. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<AskResponse>>> list(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(askService.list(family), ""));
    }

    /** Asks for a movie: straight to Seerr with a parent's unlock, otherwise it waits for one. */
    @PostMapping
    public ResponseEntity<ApiResponse<AskResponse>> ask(
            @RequestBody(required = false) AskRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(askService.ask(family, request, parentPass), ""));
    }

    /** A parent approves a waiting ask, which sends it to Seerr. */
    @PostMapping("/{id}/approve")
    public ResponseEntity<ApiResponse<AskResponse>> approve(
            @PathVariable UUID id, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(askService.approve(family, id, parentPass), ""));
    }

    /** A parent declines a waiting ask. */
    @PostMapping("/{id}/decline")
    public ResponseEntity<ApiResponse<AskResponse>> decline(
            @PathVariable UUID id, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(askService.decline(family, id, parentPass), ""));
    }
}
