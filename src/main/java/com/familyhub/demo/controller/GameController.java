package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.GameScoreRequest;
import com.familyhub.demo.dto.GameScoreResponse;
import com.familyhub.demo.dto.GameScoreResult;
import com.familyhub.demo.dto.GameExtendRequest;
import com.familyhub.demo.dto.GameSessionRequest;
import com.familyhub.demo.dto.GameSessionResponse;
import com.familyhub.demo.dto.GameSettingsRequest;
import com.familyhub.demo.dto.GameSettingsResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.GameScoreService;
import com.familyhub.demo.service.GameService;
import com.familyhub.demo.service.ParentPinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Play time bought with points, the settings that price and limit it, and the family's best scores. */
@RestController
@RequestMapping("/api/games")
@RequiredArgsConstructor
public class GameController {
    private final GameService gameService;
    private final GameScoreService gameScoreService;

    /** Prices and limits; anyone may read them. */
    @GetMapping("/settings")
    public ResponseEntity<ApiResponse<GameSettingsResponse>> settings(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(gameService.settings(family), ""));
    }

    /** Changes prices and limits (parent PIN). */
    @PutMapping("/settings")
    public ResponseEntity<ApiResponse<GameSettingsResponse>> updateSettings(
            @Valid @RequestBody GameSettingsRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(gameService.updateSettings(family, request), "Games updated"));
    }

    /** Buys play time. */
    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<GameSessionResponse>> start(
            @Valid @RequestBody GameSessionRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(gameService.start(family, request), "Have fun"));
    }

    /** Sessions running now. */
    @GetMapping("/sessions/active")
    public ResponseEntity<ApiResponse<List<GameSessionResponse>>> active(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(gameService.active(family), ""));
    }

    /** Adds time while a session runs or just after it ran out: a kid's own points, or a parent's PIN. */
    @PostMapping("/sessions/{id}/extend")
    public ResponseEntity<ApiResponse<GameSessionResponse>> extend(
            @PathVariable UUID id,
            @Valid @RequestBody GameExtendRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(gameService.extend(family, id, request), "More time"));
    }

    /** Ends a session early; nothing is refunded. Requires the active player or a parent pass once PINs are set. */
    @PostMapping("/sessions/{id}/end")
    public ResponseEntity<Void> end(
            @PathVariable UUID id,
            @AuthenticationPrincipal Family family,
            @RequestParam(required = false) UUID memberId,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        gameService.end(family, id, memberId, parentPass);
        return ResponseEntity.noContent().build();
    }

    /** Keeps a round's score under the session's player, if it beats their best. */
    @PostMapping("/sessions/{id}/scores")
    public ResponseEntity<ApiResponse<GameScoreResult>> score(
            @PathVariable UUID id,
            @Valid @RequestBody GameScoreRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(gameScoreService.record(family, id, request), ""));
    }

    /** The family's leaderboard: each member's best per game. */
    @GetMapping("/scores")
    public ResponseEntity<ApiResponse<List<GameScoreResponse>>> scores(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(gameScoreService.board(family), ""));
    }
}
