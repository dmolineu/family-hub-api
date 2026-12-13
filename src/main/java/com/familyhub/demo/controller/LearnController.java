package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.LearnSessionRequest;
import com.familyhub.demo.dto.LearnSessionResponse;
import com.familyhub.demo.dto.LearnSettingsRequest;
import com.familyhub.demo.dto.LearnSettingsResponse;
import com.familyhub.demo.dto.LearnSiteRequest;
import com.familyhub.demo.dto.LearnSiteResponse;
import com.familyhub.demo.dto.LearnTodayResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.LearnService;
import com.familyhub.demo.service.LearnSiteService;
import com.familyhub.demo.service.ParentPinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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

/**
 * Learn: the parent-managed list of fun and educational sites, its settings (free or at
 * Learn's own points rate, the kids' daily limit), and the time spent on it. Changes to
 * the list and settings need a parent's unlock ({@code X-Parent-Pass}).
 */
@RestController
@RequestMapping("/api/learn")
@RequiredArgsConstructor
public class LearnController {

    private final LearnService learnService;
    private final LearnSiteService siteService;

    /** Learn's settings; anyone may read them. */
    @GetMapping("/settings")
    public ResponseEntity<ApiResponse<LearnSettingsResponse>> settings(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(learnService.settings(family), ""));
    }

    /** Changes Learn's settings (parent unlock). */
    @PutMapping("/settings")
    public ResponseEntity<ApiResponse<LearnSettingsResponse>> updateSettings(
            @Valid @RequestBody LearnSettingsRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        return ResponseEntity.ok(new ApiResponse<>(learnService.updateSettings(family, request, parentPass),
                "Learn updated"));
    }

    /** The whole list, switched off sites too; the screen filters by person. */
    @GetMapping("/sites")
    public ResponseEntity<ApiResponse<List<LearnSiteResponse>>> sites(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(siteService.list(family), ""));
    }

    /** Adds a site (parent unlock). */
    @PostMapping("/sites")
    public ResponseEntity<ApiResponse<LearnSiteResponse>> addSite(
            @Valid @RequestBody LearnSiteRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(siteService.create(family, request, parentPass), "Site added"));
    }

    /** Changes a site (parent unlock). */
    @PutMapping("/sites/{id}")
    public ResponseEntity<ApiResponse<LearnSiteResponse>> updateSite(
            @PathVariable UUID id,
            @Valid @RequestBody LearnSiteRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        return ResponseEntity.ok(new ApiResponse<>(siteService.update(family, id, request, parentPass), "Site saved"));
    }

    /** Removes a site (parent unlock). */
    @DeleteMapping("/sites/{id}")
    public ResponseEntity<Void> deleteSite(
            @PathVariable UUID id,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        siteService.delete(family, id, parentPass);
        return ResponseEntity.noContent().build();
    }

    /** Starts time on a site. */
    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<LearnSessionResponse>> start(
            @Valid @RequestBody LearnSessionRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(learnService.start(family, request), "Have fun learning"));
    }

    /** Sessions running now. */
    @GetMapping("/sessions/active")
    public ResponseEntity<ApiResponse<List<LearnSessionResponse>>> active(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(learnService.active(family), ""));
    }

    /** Each member's Learn minutes today and their limit. */
    @GetMapping("/today")
    public ResponseEntity<ApiResponse<List<LearnTodayResponse>>> today(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(learnService.today(family), ""));
    }

    /** Stops a session early: its own member, or anyone with a parent's unlock. */
    @PostMapping("/sessions/{id}/end")
    public ResponseEntity<Void> end(
            @PathVariable UUID id,
            @AuthenticationPrincipal Family family,
            @RequestParam(required = false) UUID memberId,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        learnService.end(family, id, memberId, parentPass);
        return ResponseEntity.noContent().build();
    }
}
