package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.AuthenticatorConfirmRequest;
import com.familyhub.demo.dto.AuthenticatorSetupResponse;
import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.FamilyMemberRequest;
import com.familyhub.demo.dto.FamilyMemberResponse;
import com.familyhub.demo.dto.MemberPinRequest;
import com.familyhub.demo.dto.MemberRoleRequest;
import com.familyhub.demo.dto.MemberHatRequest;
import com.familyhub.demo.dto.MemberThemeRequest;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.FamilyMemberService;
import com.familyhub.demo.service.ParentAuthenticatorService;
import com.familyhub.demo.service.ParentPinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/family/members")
@RequiredArgsConstructor
public class FamilyMemberController {
    private final FamilyMemberService familyMemberService;
    private final ParentPinService parentPinService;
    private final ParentAuthenticatorService parentAuthenticatorService;


    @GetMapping
    public ResponseEntity<ApiResponse<List<FamilyMemberResponse>>> getFamilyMembers(@AuthenticationPrincipal Family family) {
        List<FamilyMemberResponse> members = familyMemberService.findAllMembers(family);

        return ResponseEntity.ok(new ApiResponse<>(members, "Get members"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> getFamilyMember(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(new ApiResponse<>(familyMemberService.findById(family, id), "Get member by id"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> addFamilyMember(
            @AuthenticationPrincipal Family family,
            @Valid @RequestBody FamilyMemberRequest request,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);

        FamilyMemberResponse response = familyMemberService.addFamilyMember(family, request);
        URI location = URI.create("/api/family/members/" + response.id());

        return ResponseEntity.created(location).body(
                new ApiResponse<>(response, "Family Member Added")
        );
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> updateFamilyMember(
            @AuthenticationPrincipal Family family,
            @Valid @RequestBody FamilyMemberRequest familyMemberRequest,
            @PathVariable UUID id,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        parentPinService.requireParentPassForMemberUpdateIfConfigured(family, id, familyMemberRequest.email(), parentPass);
        FamilyMemberResponse response = familyMemberService.updateFamilyMember(family, id, familyMemberRequest);
        return ResponseEntity.ok(new ApiResponse<>(response, "Family Member Updated"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteFamilyMember(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        familyMemberService.deleteFamilyMember(family, id);
        return ResponseEntity.noContent().build();
    }

    /** Makes a member a parent or a kid; needs the family password. */
    @PutMapping("/{id}/role")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> setRole(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberRoleRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(parentPinService.setRole(family, id, request), "Role updated"));
    }

    /** Picks the look a screen switches to when this member is tapped; null for the screen's own. */
    @PutMapping("/{id}/theme")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> setTheme(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberThemeRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                familyMemberService.setTheme(family, id, request.theme()), "Theme updated"));
    }

    /** Picks the look this member's screen switches to after sunset; null keeps their day look on. */
    @PutMapping("/{id}/night-theme")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> setNightTheme(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberThemeRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                familyMemberService.setNightTheme(family, id, request.theme()), "Night theme updated"));
    }

    public record MemberNotificationsRequest(
            @jakarta.validation.constraints.Email String email,
            Boolean emailAlertsEnabled,
            Boolean pushAlertsEnabled,
            String ntfyTopicUrl,
            Boolean ntfyAlertsEnabled
    ) {}

    /** Updates this member's notification preferences (email, push, and ntfy). */
    @PutMapping("/{id}/notifications")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> updateNotifications(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberNotificationsRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                familyMemberService.updateNotifications(
                        family, id, request.email(), request.emailAlertsEnabled(), request.pushAlertsEnabled(),
                        request.ntfyTopicUrl(), request.ntfyAlertsEnabled()),
                "Notification preferences updated"));
    }

    /** Puts a hat on this member's picture, or (null) takes it off. */
    @PutMapping("/{id}/hat")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> setHat(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberHatRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(familyMemberService.setHat(family, id, request.hat()), "Hat updated"));
    }

    /** Sets a parent's own PIN; needs the family password. */
    @PutMapping("/{id}/pin")
    public ResponseEntity<Void> setPin(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody MemberPinRequest request
    ) {
        parentPinService.setPin(family, id, request);
        return ResponseEntity.noContent().build();
    }

    /**
     * Starts adding an authenticator app for a parent: returns a new secret and its QR
     * link. Done by that parent or the other parent, with their PIN, code or pass.
     */
    @PostMapping("/{id}/authenticator")
    public ResponseEntity<ApiResponse<AuthenticatorSetupResponse>> startAuthenticator(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody ParentPinRequest request
    ) {
        AuthenticatorSetupResponse setup =
                parentAuthenticatorService.start(family, id, request.approverMemberId(), request.pin());
        return ResponseEntity.ok(new ApiResponse<>(setup, "Scan the code with the app"));
    }

    /** Turns the app being added on, once a code from it is typed. */
    @PostMapping("/{id}/authenticator/confirm")
    public ResponseEntity<ApiResponse<FamilyMemberResponse>> confirmAuthenticator(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody AuthenticatorConfirmRequest request
    ) {
        FamilyMemberResponse member =
                FamilyMemberResponse.toDto(parentAuthenticatorService.confirm(family, id, request.code()));
        return ResponseEntity.ok(new ApiResponse<>(member, "Authenticator app added"));
    }

    /**
     * Removes a parent's app (a lost phone, say). A POST rather than a DELETE because it
     * carries the approver's PIN in its body.
     */
    @PostMapping("/{id}/authenticator/remove")
    public ResponseEntity<Void> removeAuthenticator(
            @AuthenticationPrincipal Family family,
            @PathVariable UUID id,
            @Valid @RequestBody ParentPinRequest request
    ) {
        parentAuthenticatorService.remove(family, id, request.approverMemberId(), request.pin());
        return ResponseEntity.noContent().build();
    }
}
