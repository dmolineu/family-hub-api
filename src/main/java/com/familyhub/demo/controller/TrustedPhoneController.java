package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.ParentPassResponse;
import com.familyhub.demo.dto.TrustedPhoneDtos.PhoneUnlockRequest;
import com.familyhub.demo.dto.TrustedPhoneDtos.TrustPhoneRequest;
import com.familyhub.demo.dto.TrustedPhoneDtos.TrustedPhoneIssued;
import com.familyhub.demo.dto.TrustedPhoneDtos.TrustedPhoneSummary;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.ParentPassStore;
import com.familyhub.demo.service.ParentPinService;
import com.familyhub.demo.service.TrustedPhoneService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Parents' own phones, which are asked for a PIN only for system changes. */
@RestController
@RequestMapping("/api/family/trusted-phones")
@RequiredArgsConstructor
public class TrustedPhoneController {
    private final TrustedPhoneService trustedPhoneService;
    private final ParentPinService parentPinService;

    /** The family's trusted phones, without their secrets. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<TrustedPhoneSummary>>> list(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(trustedPhoneService.list(family), ""));
    }

    /** Trusts the phone asking, for the parent who just typed their PIN on it. */
    @PostMapping
    public ResponseEntity<ApiResponse<TrustedPhoneIssued>> trust(
            @AuthenticationPrincipal Family family, @RequestBody @Valid TrustPhoneRequest request,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(trustedPhoneService.trust(family, request.label(), parentPass), "Phone trusted"));
    }

    /** Gives a trusted phone a five-minute pass, with no PIN. */
    @PostMapping("/unlock")
    public ResponseEntity<ApiResponse<ParentPassResponse>> unlock(
            @AuthenticationPrincipal Family family, @RequestBody @Valid PhoneUnlockRequest request) {
        ParentPassStore.Pass pass = trustedPhoneService.unlock(family, request.token());
        return ResponseEntity.ok(new ApiResponse<>(new ParentPassResponse(pass.token(), pass.expiresAt()), "Unlocked"));
    }

    /** Stops trusting a phone. Any parent's pass will do: this only ever takes access away. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remove(
            @AuthenticationPrincipal Family family, @PathVariable UUID id,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        trustedPhoneService.remove(family, id);
        return ResponseEntity.noContent().build();
    }
}
