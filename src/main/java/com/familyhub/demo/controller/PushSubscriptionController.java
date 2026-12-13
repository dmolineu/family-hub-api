package com.familyhub.demo.controller;

import com.familyhub.demo.config.InboxProperties;
import com.familyhub.demo.config.NtfyProperties;
import com.familyhub.demo.config.PushProperties;
import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.PushSubscription;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.PushSubscriptionRepository;
import com.familyhub.demo.service.AlertDispatchService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Manages browser/PWA Web Push subscriptions and delivery channel status. */
@RestController
@RequestMapping("/api/push")
@RequiredArgsConstructor
public class PushSubscriptionController {
    private final PushProperties pushProperties;
    private final InboxProperties inboxProperties;
    private final NtfyProperties ntfyProperties;
    private final PushSubscriptionRepository pushSubscriptionRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final AlertDispatchService alertDispatchService;
    private final Clock clock;

    public record PushConfigResponse(
            boolean pushEnabled,
            boolean emailEnabled,
            boolean ntfyDefaultConfigured,
            String vapidPublicKey,
            int subscriptionCount
    ) {}

    public record SubscribeRequest(
            @NotBlank String endpoint,
            @NotBlank String p256dh,
            @NotBlank String auth,
            UUID memberId,
            String deviceLabel
    ) {}

    public record UnsubscribeRequest(@NotBlank String endpoint) {}

    public record TestAlertRequest(UUID memberId) {}

    public record PushSubscriptionResponse(UUID id, UUID memberId, String deviceLabel, Instant createdAt) {}

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<PushConfigResponse>> config(@AuthenticationPrincipal Family family) {
        int count = pushSubscriptionRepository.findByFamily(family).size();
        return ResponseEntity.ok(new ApiResponse<>(
                new PushConfigResponse(
                        pushProperties.isConfigured(),
                        inboxProperties.configured(),
                        ntfyProperties.isDefaultConfigured(),
                        pushProperties.isConfigured() ? pushProperties.getVapidPublicKey().trim() : "",
                        count
                ),
                ""
        ));
    }

    @GetMapping("/subscriptions")
    public ResponseEntity<ApiResponse<List<PushSubscriptionResponse>>> list(@AuthenticationPrincipal Family family) {
        List<PushSubscriptionResponse> subs = pushSubscriptionRepository.findByFamily(family).stream()
                .map(s -> new PushSubscriptionResponse(
                        s.getId(),
                        s.getMember() == null ? null : s.getMember().getId(),
                        s.getDeviceLabel(),
                        s.getCreatedAt()
                ))
                .toList();
        return ResponseEntity.ok(new ApiResponse<>(subs, ""));
    }

    @PostMapping("/subscriptions")
    @Transactional
    public ResponseEntity<ApiResponse<PushSubscriptionResponse>> subscribe(
            @Valid @RequestBody SubscribeRequest request,
            @AuthenticationPrincipal Family family
    ) {
        FamilyMember member = null;
        if (request.memberId() != null) {
            member = familyMemberRepository.findById(request.memberId())
                    .filter(m -> m.getFamily().getId().equals(family.getId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.memberId()));
        }

        PushSubscription sub = pushSubscriptionRepository.findByEndpoint(request.endpoint().trim())
                .orElseGet(PushSubscription::new);
        sub.setFamily(family);
        sub.setMember(member);
        sub.setEndpoint(request.endpoint().trim());
        sub.setP256dh(request.p256dh().trim());
        sub.setAuth(request.auth().trim());
        sub.setDeviceLabel(request.deviceLabel() == null ? null : request.deviceLabel().trim());
        if (sub.getCreatedAt() == null) {
            sub.setCreatedAt(Instant.now(clock));
        }
        PushSubscription saved = pushSubscriptionRepository.save(sub);

        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(
                new PushSubscriptionResponse(
                        saved.getId(),
                        saved.getMember() == null ? null : saved.getMember().getId(),
                        saved.getDeviceLabel(),
                        saved.getCreatedAt()
                ),
                "Push notifications enabled on this device"
        ));
    }

    @DeleteMapping("/subscriptions")
    @Transactional
    public ResponseEntity<Void> unsubscribe(
            @Valid @RequestBody UnsubscribeRequest request,
            @AuthenticationPrincipal Family family
    ) {
        pushSubscriptionRepository.deleteByFamilyAndEndpoint(family, request.endpoint().trim());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/test")
    public ResponseEntity<ApiResponse<AlertDispatchService.DispatchResult>> sendTest(
            @RequestBody(required = false) TestAlertRequest request,
            @AuthenticationPrincipal Family family
    ) {
        UUID memberId = request == null ? null : request.memberId();
        AlertDispatchService.DispatchResult result = alertDispatchService.sendTest(family, memberId);
        return ResponseEntity.ok(new ApiResponse<>(result, "Test alert sent"));
    }
}
