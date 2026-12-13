package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.model.EventCountdown;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.EventCountdownRepository;
import com.familyhub.demo.service.FamilyEventBus;
import com.familyhub.demo.service.FamilyTimezoneResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Calendar event countdown chips toggled from Event Details. */
@RestController
@RequestMapping("/api/countdowns")
@RequiredArgsConstructor
public class EventCountdownController {
    private final EventCountdownRepository repository;
    private final FamilyEventBus eventBus;
    private final Clock clock;

    public record CountdownResponse(UUID id, String eventKey, String title, LocalDate targetDate, long daysRemaining) {}

    public record ToggleCountdownRequest(
            @NotBlank String eventKey,
            @NotBlank String title,
            @NotNull LocalDate targetDate,
            boolean enabled
    ) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<CountdownResponse>>> list(@AuthenticationPrincipal Family family) {
        LocalDate today = familyToday(family);
        List<CountdownResponse> items = repository
                .findByFamilyAndTargetDateGreaterThanEqualOrderByTargetDateAsc(family, today)
                .stream()
                .map(c -> new CountdownResponse(
                        c.getId(),
                        c.getEventKey(),
                        c.getTitle(),
                        c.getTargetDate(),
                        ChronoUnit.DAYS.between(today, c.getTargetDate())
                ))
                .toList();
        return ResponseEntity.ok(new ApiResponse<>(items, ""));
    }

    @PutMapping
    @Transactional
    public ResponseEntity<ApiResponse<CountdownResponse>> toggle(
            @Valid @RequestBody ToggleCountdownRequest request,
            @AuthenticationPrincipal Family family
    ) {
        String key = request.eventKey().trim();
        if (!request.enabled()) {
            repository.deleteByFamilyAndEventKey(family, key);
            eventBus.publish(family.getId(), "calendar");
            return ResponseEntity.ok(new ApiResponse<>(null, "Countdown removed"));
        }
        EventCountdown entity = repository.findByFamilyAndEventKey(family, key)
                .orElseGet(EventCountdown::new);
        entity.setFamily(family);
        entity.setEventKey(key);
        entity.setTitle(request.title().trim());
        entity.setTargetDate(request.targetDate());
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(Instant.now(clock));
        }
        EventCountdown saved = repository.save(entity);
        eventBus.publish(family.getId(), "calendar");
        LocalDate today = familyToday(family);
        return ResponseEntity.ok(new ApiResponse<>(
                new CountdownResponse(
                        saved.getId(),
                        saved.getEventKey(),
                        saved.getTitle(),
                        saved.getTargetDate(),
                        ChronoUnit.DAYS.between(today, saved.getTargetDate())
                ),
                "Countdown enabled"
        ));
    }

    private LocalDate familyToday(Family family) {
        ZoneId zone = ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
        return Instant.now(clock).atZone(zone).toLocalDate();
    }
}
