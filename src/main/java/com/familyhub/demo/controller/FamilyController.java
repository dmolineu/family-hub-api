package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.FamilyRequest;
import com.familyhub.demo.dto.FamilyResponse;
import com.familyhub.demo.dto.ParentPassResponse;
import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.FamilyService;
import com.familyhub.demo.service.ParentPassStore;
import com.familyhub.demo.service.ParentPinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FamilyController {
    private final FamilyService familyService;
    private final ParentPinService parentPinService;

    @GetMapping("/family")
    ResponseEntity<ApiResponse<FamilyResponse>> findFamilyById(@AuthenticationPrincipal Family family) {
        FamilyResponse response = familyService.findFamilyResponse(family.getId());
        return ResponseEntity.ok(new ApiResponse<>(response, "Family Found"));
    }

    @PutMapping("/family")
    ResponseEntity<ApiResponse<FamilyResponse>> updateFamily(
            @AuthenticationPrincipal Family family,
            @RequestBody @Valid FamilyRequest update,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        FamilyResponse response = familyService.updateFamily(family.getId(), update);
        return ResponseEntity.ok(new ApiResponse<>(response, "Update"));
    }

    /**
     * Checks a parent's face and PIN (or app code) to unlock a screen such as Family
     * Settings or Preferences. Wrong tries count, and lock that parent, exactly as when
     * approving chores. Answers with a five-minute pass that the steps made once unlocked
     * send in place of the PIN.
     */
    @PostMapping("/family/unlock")
    ResponseEntity<ApiResponse<ParentPassResponse>> unlock(@AuthenticationPrincipal Family family,
                                                           @RequestBody @Valid ParentPinRequest request) {
        ParentPassStore.Pass pass = parentPinService.unlock(family, request.approverMemberId(), request.pin());
        return ResponseEntity.ok(new ApiResponse<>(new ParentPassResponse(pass.token(), pass.expiresAt()), "Unlocked"));
    }

    @DeleteMapping("/family")
    ResponseEntity<Void> deleteFamily(
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        familyService.deleteFamily(family.getId());
        return ResponseEntity.noContent().build();
    }
}
