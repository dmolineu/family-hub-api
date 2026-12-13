package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.DeviceTokenService;
import com.familyhub.demo.service.ParentPinService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Track K: manage revocable device tokens and approve TV-style wall pairing codes. */
@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceController {
    private final DeviceTokenService deviceTokenService;
    private final ParentPinService parentPinService;

    public record CreateDeviceRequest(@NotBlank String name, String deviceType) {}

    public record ApprovePairingRequest(@NotBlank String code, String name) {}

    @GetMapping
    public ResponseEntity<ApiResponse<List<DeviceTokenService.DeviceSummary>>> list(
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(deviceTokenService.listActive(family), ""));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<DeviceTokenService.IssuedDevice>> create(
            @Valid @RequestBody CreateDeviceRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(
                        deviceTokenService.issue(family, request.name(), request.deviceType()),
                        "Device token created"
                ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(
            @PathVariable UUID id,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        deviceTokenService.revoke(family, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/pair/approve")
    public ResponseEntity<ApiResponse<DeviceTokenService.DeviceSummary>> approvePairing(
            @Valid @RequestBody ApprovePairingRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        return ResponseEntity.ok(new ApiResponse<>(
                deviceTokenService.approvePairing(family, request.code(), request.name()),
                "Wall display paired"
        ));
    }
}
