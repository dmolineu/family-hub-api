package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyPhoto;
import com.familyhub.demo.repository.FamilyPhotoRepository;
import com.familyhub.demo.service.FamilyTimezoneResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** "On This Day" photo memories and per-photo slideshow hiding. */
@RestController
@RequestMapping("/api/photos")
@RequiredArgsConstructor
public class PhotoMemoriesController {
    private final FamilyPhotoRepository familyPhotoRepository;
    private final Clock clock;

    public record OnThisDayMemory(UUID id, int yearsAgo, LocalDate takenDate, String thumbnailUrl, String contentUrl) {}

    public record SlideshowHiddenRequest(boolean hidden) {}

    @GetMapping("/on-this-day")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<OnThisDayMemory>>> onThisDay(@AuthenticationPrincipal Family family) {
        ZoneId zone = ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
        LocalDate today = Instant.now(clock).atZone(zone).toLocalDate();

        List<OnThisDayMemory> memories = familyPhotoRepository.findSummariesByFamily(family).stream()
                .filter(summary -> {
                    LocalDate d = summary.createdAt().atZone(zone).toLocalDate();
                    return d.getYear() < today.getYear()
                            && d.getMonthValue() == today.getMonthValue()
                            && d.getDayOfMonth() == today.getDayOfMonth();
                })
                .map(summary -> {
                    LocalDate d = summary.createdAt().atZone(zone).toLocalDate();
                    return new OnThisDayMemory(
                            summary.id(),
                            today.getYear() - d.getYear(),
                            d,
                            "/api/photos/" + summary.id() + "/thumbnail",
                            "/api/photos/" + summary.id() + "/content"
                    );
                })
                .limit(6)
                .toList();

        return ResponseEntity.ok(new ApiResponse<>(memories, ""));
    }

    @PutMapping("/{id}/slideshow-hidden")
    @Transactional
    public ResponseEntity<Void> setSlideshowHidden(
            @PathVariable UUID id,
            @RequestBody SlideshowHiddenRequest request,
            @AuthenticationPrincipal Family family
    ) {
        FamilyPhoto photo = familyPhotoRepository.findByIdAndFamily(id, family)
                .orElseThrow(() -> new ResourceNotFoundException("Photo", id));
        photo.setHiddenFromSlideshow(request.hidden());
        familyPhotoRepository.save(photo);
        return ResponseEntity.noContent().build();
    }
}
